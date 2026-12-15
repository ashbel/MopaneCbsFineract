/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.fineract.infrastructure.hooks.processor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;

import org.apache.fineract.infrastructure.hooks.domain.HookConfiguration;
import org.apache.fineract.infrastructure.hooks.processor.data.SmsProviderData;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

/**
 * Checks that {@link HookHttpClient} sends the same requests the Retrofit 1 client did, verifies
 * TLS, and times out.
 */
public class HookHttpClientTest {

    private static final long WAIT_SECONDS = 10;

    private HttpServer server;
    private final BlockingQueue<Recorded> requests = new LinkedBlockingQueue<>();
    private volatile int responseStatus = 200;
    private volatile String responseBody = "";
    private volatile long responseDelayMillis = 0;

    private final HookHttpClient client = new HookHttpClient(10, 30);

    @Before
    public void startServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/", this::handle);
        this.server.start();
    }

    @After
    public void stopServer() {
        this.server.stop(0);
    }

    @Test
    public void jsonRequestCarriesHookHeadersAndGsonBody() throws Exception {
        final JsonObject body = new JsonObject();
        body.addProperty("clientId", 7);
        body.addProperty("note", "a<b");

        this.client.sendJsonRequest(url("/hook"), "CLIENT", "CREATE", "default", "https://cbs.example/api", body)
                .get(WAIT_SECONDS, TimeUnit.SECONDS);

        final Recorded request = take();
        assertEquals("POST", request.method);
        // Retrofit appended "/" to the configured URL.
        assertEquals("/hook/", request.path);
        assertEquals(HookHttpClient.JSON_CONTENT_TYPE, request.header("Content-Type"));
        assertEquals("CLIENT", request.header(HookHttpClient.ENTITY_HEADER));
        assertEquals("CREATE", request.header(HookHttpClient.ACTION_HEADER));
        assertEquals("default", request.header(HookHttpClient.TENANT_HEADER));
        assertEquals("https://cbs.example/api", request.header(HookHttpClient.ENDPOINT_HEADER));
        // Gson's default HTML escaping, as before.
        assertEquals("{\"clientId\":7,\"note\":\"a\\u003cb\"}", request.body);
    }

    @Test
    public void nullHeaderValuesAreLeftOut() throws Exception {
        this.client.sendJsonRequest(url("/hook/"), "CLIENT", "CREATE", "default", null, new JsonObject())
                .get(WAIT_SECONDS, TimeUnit.SECONDS);

        final Recorded request = take();
        assertEquals("/hook/", request.path);
        assertNull(request.header(HookHttpClient.ENDPOINT_HEADER));
    }

    @Test
    public void formRequestIsUrlEncodedAndSkipsNullValues() throws Exception {
        final Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("name", "Jane Doe");
        fields.put("amount", 12.5);
        fields.put("symbols", "a&b=c");
        fields.put("missing", null);

        this.client.sendFormRequest(url("/hook"), "LOAN", "DISBURSE", "default", "https://cbs.example/api", fields)
                .get(WAIT_SECONDS, TimeUnit.SECONDS);

        final Recorded request = take();
        assertEquals(HookHttpClient.FORM_CONTENT_TYPE, request.header("Content-Type"));
        assertEquals("LOAN", request.header(HookHttpClient.ENTITY_HEADER));
        assertEquals("name=Jane+Doe&amount=12.5&symbols=a%26b%3Dc", request.body);
    }

    @Test
    public void smsBridgeRequestCarriesApiKeyNotEndpoint() throws Exception {
        final JsonObject body = new JsonObject();
        body.addProperty("mobileNo", "0771234567");

        this.client.sendSmsBridgeRequest(url(""), "sms", "send", "default", "key-123", body).get(WAIT_SECONDS,
                TimeUnit.SECONDS);

        final Recorded request = take();
        assertEquals("/", request.path);
        assertEquals("key-123", request.header(HookHttpClient.API_KEY_HEADER));
        assertEquals("sms", request.header(HookHttpClient.ENTITY_HEADER));
        assertNull(request.header(HookHttpClient.ENDPOINT_HEADER));
        assertEquals("{\"mobileNo\":\"0771234567\"}", request.body);
    }

    @Test
    public void smsBridgeConfigRequestReturnsTheApiKey() {
        this.responseBody = "\"key-456\"";
        assertEquals("key-456", this.client.sendSmsBridgeConfigRequest(url("/bridge"), smsProviderData()));

        final Recorded request = take();
        assertEquals("POST", request.method);
        assertEquals("/bridge/configuration", request.path);
        assertEquals(HookHttpClient.JSON_CONTENT_TYPE, request.header("Content-Type"));
        assertTrue(request.body, request.body.contains("\"tenantId\":\"default\""));

        // Gson, as Retrofit's converter did, also accepts a bare token.
        this.responseBody = "key-789";
        assertEquals("key-789", this.client.sendSmsBridgeConfigRequest(url("/bridge"), smsProviderData()));
    }

    @Test
    public void smsBridgeConfigRequestFailsOnErrorStatus() {
        this.responseStatus = 500;
        try {
            this.client.sendSmsBridgeConfigRequest(url("/bridge"), smsProviderData());
            fail("expected HookDeliveryException");
        } catch (final HookDeliveryException expected) {
            assertTrue(expected.getMessage().contains("500"));
        }
    }

    @Test
    public void anyHttpStatusCountsAsReachable() {
        this.responseStatus = 405;
        assertTrue(this.client.isReachable(url("/hook")));
        final Recorded request = take();
        assertEquals("GET", request.method);
        assertEquals("/hook/", request.path);
    }

    @Test
    public void noResponseIsUnreachable() throws IOException {
        final int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        assertFalse(this.client.isReachable("http://127.0.0.1:" + closedPort + "/hook"));
        assertFalse(this.client.isReachable(""));
        assertFalse(this.client.isReachable("not a url"));
    }

    @Test
    public void badUrlFailsTheFutureInsteadOfThrowing() throws Exception {
        final CompletableFuture<?> future = this.client.sendJsonRequest("", "CLIENT", "CREATE", "default", null,
                new JsonObject());
        assertTrue(future.isCompletedExceptionally());
    }

    @Test
    public void slowReceiverTimesOut() throws Exception {
        this.responseDelayMillis = 3000;
        final HookHttpClient impatient = new HookHttpClient(java.net.http.HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build(), Duration.ofMillis(300));

        try {
            impatient.sendJsonRequest(url("/hook"), "CLIENT", "CREATE", "default", null, new JsonObject())
                    .get(WAIT_SECONDS, TimeUnit.SECONDS);
            fail("expected a timeout");
        } catch (final ExecutionException expected) {
            assertTrue(String.valueOf(expected.getCause()), expected.getCause() instanceof HttpTimeoutException);
        }
        try {
            impatient.sendSmsBridgeConfigRequest(url("/bridge"), smsProviderData());
            fail("expected HookDeliveryException");
        } catch (final HookDeliveryException expected) {
            assertTrue(String.valueOf(expected.getCause()), expected.getCause() instanceof HttpTimeoutException);
        }
    }

    @Test
    public void selfSignedCertificateIsRejected() throws Exception {
        final HttpsServer https = startSelfSignedHttpsServer();
        try {
            final String httpsUrl = "https://localhost:" + https.getAddress().getPort() + "/hook";

            assertFalse("the old client trusted every certificate; this one must not",
                    this.client.isReachable(httpsUrl));
            try {
                this.client.sendJsonRequest(httpsUrl, "CLIENT", "CREATE", "default", null, new JsonObject())
                        .get(WAIT_SECONDS, TimeUnit.SECONDS);
                fail("expected a TLS failure");
            } catch (final ExecutionException expected) {
                assertTrue(String.valueOf(expected.getCause()), expected.getCause() instanceof SSLHandshakeException);
            }
            assertTrue("no request may reach a server whose certificate failed", this.requests.isEmpty());
        } finally {
            https.stop(0);
        }
    }

    @Test
    public void resolveDropsOneTrailingSlashLikeRetrofit() {
        assertEquals("http://h/x/", HookHttpClient.resolve("http://h/x", "/").toString());
        assertEquals("http://h/x/", HookHttpClient.resolve("http://h/x/", "/").toString());
        assertEquals("http://h/x/configuration", HookHttpClient.resolve("http://h/x/", "/configuration").toString());
    }

    @Test
    public void formEncodeHandlesEmptyAndNullMaps() {
        assertEquals("", HookHttpClient.formEncode(null));
        assertEquals("", HookHttpClient.formEncode(new HashMap<String, Object>()));
    }

    private String url(final String path) {
        return "http://127.0.0.1:" + this.server.getAddress().getPort() + path;
    }

    private void handle(final HttpExchange exchange) throws IOException {
        final String body;
        try (InputStream in = exchange.getRequestBody()) {
            body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        this.requests.add(new Recorded(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                new HashMap<>(exchange.getRequestHeaders()), body));
        if (this.responseDelayMillis > 0) {
            try {
                Thread.sleep(this.responseDelayMillis);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        final byte[] response = this.responseBody.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(this.responseStatus, response.length == 0 ? -1 : response.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(response);
        }
    }

    private Recorded take() {
        try {
            final Recorded request = this.requests.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertNotNull("no request reached the test server", request);
            return request;
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private static SmsProviderData smsProviderData() {
        final SmsProviderData data = new SmsProviderData(new java.util.HashSet<HookConfiguration>());
        data.setTenantId("default");
        return data;
    }

    /* A throwaway self-signed certificate made with the JDK's keytool. */
    private HttpsServer startSelfSignedHttpsServer() throws Exception {
        final File dir = Files.createTempDirectory("hook-tls").toFile();
        final File keystore = new File(dir, "self-signed.p12");
        final char[] password = "changeit".toCharArray();
        final String keytool = System.getProperty("java.home") + File.separator + "bin" + File.separator + "keytool";
        final Process process = new ProcessBuilder(keytool, "-genkeypair", "-alias", "hook", "-keyalg", "RSA",
                "-keysize", "2048", "-validity", "1", "-dname", "CN=localhost", "-ext", "SAN=dns:localhost,ip:127.0.0.1",
                "-storetype", "PKCS12", "-keystore", keystore.getAbsolutePath(), "-storepass", new String(password),
                "-keypass", new String(password)).redirectErrorStream(true).start();
        if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0) {
            throw new IllegalStateException("keytool failed: " + new String(process.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8));
        }

        final KeyStore store = KeyStore.getInstance("PKCS12");
        try (FileInputStream in = new FileInputStream(keystore)) {
            store.load(in, password);
        }
        final KeyManagerFactory keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagers.init(store, password);
        final SSLContext context = SSLContext.getInstance("TLS");
        context.init(keyManagers.getKeyManagers(), null, null);

        final HttpsServer https = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        https.setHttpsConfigurator(new HttpsConfigurator(context));
        https.createContext("/", this::handle);
        https.start();
        keystore.delete();
        dir.delete();
        return https;
    }

    private static final class Recorded {

        final String method;
        final String path;
        final Map<String, List<String>> headers;
        final String body;

        Recorded(final String method, final String path, final Map<String, List<String>> headers, final String body) {
            this.method = method;
            this.path = path;
            this.headers = headers;
            this.body = body;
        }

        String header(final String name) {
            for (final Map.Entry<String, List<String>> entry : this.headers.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(name)) {
                    return entry.getValue().get(0);
                }
            }
            return null;
        }
    }
}
