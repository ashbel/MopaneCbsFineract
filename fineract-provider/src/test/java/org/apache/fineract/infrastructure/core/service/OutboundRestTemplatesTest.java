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
package org.apache.fineract.infrastructure.core.service;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.time.Duration;

import org.junit.Test;
import org.springframework.web.client.ResourceAccessException;

import com.sun.net.httpserver.HttpServer;

public class OutboundRestTemplatesTest {

    @Test
    public void readTimeoutStopsWaitingForASlowProvider() throws Exception {
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try {
                Thread.sleep(3000);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            final long started = System.nanoTime();
            try {
                OutboundRestTemplates.withTimeouts(Duration.ofSeconds(2), Duration.ofMillis(300))
                        .getForObject("http://127.0.0.1:" + server.getAddress().getPort() + "/", String.class);
                fail("expected a read timeout");
            } catch (final ResourceAccessException expected) {
                assertTrue(String.valueOf(expected.getCause()), expected.getCause() instanceof SocketTimeoutException);
            }
            assertTrue("gave up well before the server answered", System.nanoTime() - started < 2_000_000_000L);
        } finally {
            server.stop(0);
        }
    }
}
