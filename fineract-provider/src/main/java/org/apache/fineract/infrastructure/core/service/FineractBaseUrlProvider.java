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

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The public base URL of this Fineract API, taken from configuration ({@value #PROPERTY}, or the
 * {@value #ENV_VARIABLE} environment variable).
 *
 * It used to be derived from the first HTTP request after startup and stored in the
 * {@code baseUrl} system property, which let whoever sent that request (and its Host header)
 * decide the URL that hooks hand to external systems. It is now fixed at startup.
 */
@Component
public class FineractBaseUrlProvider {

    public static final String PROPERTY = "fineract.base-url";
    public static final String ENV_VARIABLE = "FINERACT_BASE_URL";

    private static final Logger logger = LoggerFactory.getLogger(FineractBaseUrlProvider.class);

    private final String baseUrl;

    public FineractBaseUrlProvider(@Value("${" + PROPERTY + ":}") final String configuredBaseUrl) {
        this.baseUrl = normalise(configuredBaseUrl);
        if (this.baseUrl == null) {
            logger.warn("{} is not set ({} environment variable): hooks that send the Fineract base URL will fail until it is",
                    PROPERTY, ENV_VARIABLE);
        } else {
            logger.info("Fineract base URL: {}", this.baseUrl);
        }
    }

    /**
     * @return the configured base URL, always ending in {@code /}
     * @throws IllegalStateException
     *             if no base URL is configured
     */
    public String getBaseUrl() {
        if (this.baseUrl == null) {
            throw new IllegalStateException("The Fineract base URL is not configured: set the " + PROPERTY + " property or the "
                    + ENV_VARIABLE + " environment variable, e.g. https://cbs.example.com/fineract-provider/api/v1/");
        }
        return this.baseUrl;
    }

    public boolean isConfigured() {
        return this.baseUrl != null;
    }

    private static String normalise(final String value) {
        if (value == null || value.trim().isEmpty()) { return null; }
        final String trimmed = value.trim();
        final URI uri;
        try {
            uri = new URI(trimmed);
        } catch (final URISyntaxException e) {
            throw new IllegalArgumentException(PROPERTY + " is not a valid URL: " + trimmed, e);
        }
        final String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!("http".equals(scheme) || "https".equals(scheme)) || uri.getHost() == null) {
            throw new IllegalArgumentException(PROPERTY + " must be an absolute http(s) URL: " + trimmed);
        }
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException(PROPERTY + " must not have a query or fragment: " + trimmed);
        }
        return trimmed.endsWith("/") ? trimmed : trimmed + "/";
    }
}
