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

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import org.apache.fineract.infrastructure.hooks.processor.data.SmsProviderData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

/**
 * Sends web hook and SMS bridge requests.
 *
 * <p>Replaces the Retrofit 1 / OkHttp 2 client. The requests it sends are the same: the URLs,
 * headers, bodies and content types. Unlike the old client, it:
 * <ul>
 * <li>verifies TLS certificates and host names with the JVM's default trust store (the old one
 * trusted every certificate)</li>
 * <li>applies connect and request timeouts</li>
 * </ul>
 */
@Component
public class HookHttpClient {

    public static final String ENTITY_HEADER = "X-Fineract-Entity";
    public static final String ACTION_HEADER = "X-Fineract-Action";
    public static final String TENANT_HEADER = "Fineract-Platform-TenantId";
    public static final String ENDPOINT_HEADER = "X-Fineract-Endpoint";
    public static final String API_KEY_HEADER = "X-Fineract-API-Key";

    static final String JSON_CONTENT_TYPE = "application/json; charset=UTF-8";
    static final String FORM_CONTENT_TYPE = "application/x-www-form-urlencoded; charset=UTF-8";

    private static final Logger logger = LoggerFactory.getLogger(HookHttpClient.class);

    /* Retrofit's default converter was a plain new Gson(); keep the same serialisation. */
    private final Gson gson = new Gson();
    private final HttpClient httpClient;
    private final Duration requestTimeout;

    @Autowired
    public HookHttpClient(@Value("${fineract.hooks.http.connect-timeout-seconds:10}") final long connectTimeoutSeconds,
            @Value("${fineract.hooks.http.request-timeout-seconds:30}") final long requestTimeoutSeconds) {
        this(HttpClient.newBuilder()
                // The old client spoke HTTP/1.1; an h2c upgrade header can upset simple receivers.
                .version(HttpClient.Version.HTTP_1_1)
                // OkHttp followed redirects; NORMAL does too, but never from https to http.
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(connectTimeoutSeconds))
                .build(), Duration.ofSeconds(requestTimeoutSeconds));
    }

    HookHttpClient(final HttpClient httpClient, final Duration requestTimeout) {
        this.httpClient = httpClient;
        this.requestTimeout = requestTimeout;
    }

    /**
     * GET {@code url}/ to check that a hook URL is reachable.
     *
     * @return true if the server answered with any HTTP status, false if no response was received
     *         (bad host, refused connection, TLS failure, timeout). The old validation accepted any
     *         HTTP error status, because the receiver often only accepts POST.
     */
    public boolean isReachable(final String url) {
        try {
            final HttpRequest request = request(url, "/").GET().build();
            this.httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            return true;
        } catch (final IOException | IllegalArgumentException e) {
            logger.info("Hook URL {} is not reachable: {}", url, e.toString());
            return false;
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** POST a JSON payload to a web hook. The request is sent asynchronously and the outcome is logged. */
    public CompletableFuture<HttpResponse<Void>> sendJsonRequest(final String url, final String entityHeader,
            final String actionHeader, final String tenantHeader, final String endpointHeader, final JsonObject body) {
        return sendAsync(url, () -> {
            final HttpRequest.Builder builder = request(url, "/").header("Content-Type", JSON_CONTENT_TYPE);
            header(builder, ENTITY_HEADER, entityHeader);
            header(builder, ACTION_HEADER, actionHeader);
            header(builder, TENANT_HEADER, tenantHeader);
            header(builder, ENDPOINT_HEADER, endpointHeader);
            return builder.POST(HttpRequest.BodyPublishers.ofString(this.gson.toJson(body), StandardCharsets.UTF_8))
                    .build();
        });
    }

    /** POST a form-encoded payload to a web hook. The request is sent asynchronously and the outcome is logged. */
    public CompletableFuture<HttpResponse<Void>> sendFormRequest(final String url, final String entityHeader,
            final String actionHeader, final String tenantHeader, final String endpointHeader, final Map<String, ?> fields) {
        return sendAsync(url, () -> {
            final HttpRequest.Builder builder = request(url, "/").header("Content-Type", FORM_CONTENT_TYPE);
            header(builder, ENTITY_HEADER, entityHeader);
            header(builder, ACTION_HEADER, actionHeader);
            header(builder, TENANT_HEADER, tenantHeader);
            header(builder, ENDPOINT_HEADER, endpointHeader);
            return builder.POST(HttpRequest.BodyPublishers.ofString(formEncode(fields), StandardCharsets.UTF_8))
                    .build();
        });
    }

    /** POST a message to the SMS bridge. The request is sent asynchronously and the outcome is logged. */
    public CompletableFuture<HttpResponse<Void>> sendSmsBridgeRequest(final String url, final String entityHeader,
            final String actionHeader, final String tenantHeader, final String apiKeyHeader, final JsonObject body) {
        return sendAsync(url, () -> {
            final HttpRequest.Builder builder = request(url, "/").header("Content-Type", JSON_CONTENT_TYPE);
            header(builder, ENTITY_HEADER, entityHeader);
            header(builder, ACTION_HEADER, actionHeader);
            header(builder, TENANT_HEADER, tenantHeader);
            header(builder, API_KEY_HEADER, apiKeyHeader);
            return builder.POST(HttpRequest.BodyPublishers.ofString(this.gson.toJson(body), StandardCharsets.UTF_8))
                    .build();
        });
    }

    /**
     * POST the SMS provider configuration to {@code url}/configuration and return the API key the
     * bridge answers with.
     *
     * @throws HookDeliveryException if no response arrives or the status is not 2xx
     */
    public String sendSmsBridgeConfigRequest(final String url, final SmsProviderData config) {
        final HttpRequest request = request(url, "/configuration").header("Content-Type", JSON_CONTENT_TYPE)
                .POST(HttpRequest.BodyPublishers.ofString(this.gson.toJson(config), StandardCharsets.UTF_8)).build();
        final HttpResponse<String> response;
        try {
            response = this.httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (final IOException e) {
            throw new HookDeliveryException("SMS bridge configuration request to " + url + " failed", e);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HookDeliveryException("SMS bridge configuration request to " + url + " was interrupted", e);
        }
        if (response.statusCode() / 100 != 2) {
            throw new HookDeliveryException("SMS bridge configuration request to " + url + " returned HTTP "
                    + response.statusCode());
        }
        // Retrofit decoded the body with Gson, which also accepts an unquoted token.
        return this.gson.fromJson(response.body(), String.class);
    }

    private CompletableFuture<HttpResponse<Void>> sendAsync(final String url, final Supplier<HttpRequest> requestSupplier) {
        final HttpRequest request;
        try {
            request = requestSupplier.get();
        } catch (final IllegalArgumentException e) {
            // A malformed or empty URL was reported through the callback, not thrown, by Retrofit.
            logger.info("URL : {}\tFailed : {}", url, e.toString());
            return CompletableFuture.failedFuture(e);
        }
        return this.httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete((response, error) -> {
            if (error != null) {
                logger.info("URL : {}\tFailed : {}", url, error.toString());
            } else {
                logger.info("URL : {}\tStatus : {}", url, response.statusCode());
            }
        });
    }

    private HttpRequest.Builder request(final String url, final String relativePath) {
        return HttpRequest.newBuilder(resolve(url, relativePath)).timeout(this.requestTimeout);
    }

    /**
     * Joins the configured URL and a relative path the way Retrofit 1 did: drop one trailing slash
     * from the URL, then append the path. {@code http://h/x} and {@code http://h/x/} both become
     * {@code http://h/x/}.
     */
    static URI resolve(final String url, final String relativePath) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("Hook URL is empty");
        }
        final String base = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        return URI.create(base + relativePath);
    }

    /* Retrofit left a header out when its value was null. */
    private static void header(final HttpRequest.Builder builder, final String name, final String value) {
        if (value != null) {
            builder.header(name, value);
        }
    }

    /* Retrofit's @FieldMap: URLEncoder-encoded, String.valueOf for values, null values skipped. */
    static String formEncode(final Map<String, ?> fields) {
        final StringJoiner joiner = new StringJoiner("&");
        if (fields != null) {
            for (final Map.Entry<String, ?> field : fields.entrySet()) {
                if (field.getValue() == null) {
                    continue;
                }
                joiner.add(URLEncoder.encode(field.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(String.valueOf(field.getValue()), StandardCharsets.UTF_8));
            }
        }
        return joiner.toString();
    }
}
