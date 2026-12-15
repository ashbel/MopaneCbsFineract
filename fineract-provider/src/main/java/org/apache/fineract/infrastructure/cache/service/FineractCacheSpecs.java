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
package org.apache.fineract.infrastructure.cache.service;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.cache.caffeine.CaffeineCacheManager;

/**
 * Declares every local (single node) cache and builds the Caffeine-backed {@link CaffeineCacheManager}.
 *
 * <p>
 * This replaces {@code ehcache.xml}. Every cache name used by {@code @Cacheable} / {@code @CacheEvict} must be
 * declared here: dynamic cache creation is switched off so that an undeclared name fails fast, as it did with
 * Ehcache.
 */
public final class FineractCacheSpecs {

    static final long DEFAULT_MAXIMUM_SIZE = 10_000L;

    static final Duration TWO_FACTOR_ACCESS_TOKEN_IDLE_TIMEOUT = Duration.ofHours(2);

    /** Cache name to idle timeout; {@code null} means the entry never expires. */
    private static final Map<String, Duration> SPECS;

    static {
        final Map<String, Duration> specs = new LinkedHashMap<>();
        specs.put("users", null);
        specs.put("usersByUsername", null);
        specs.put("tenantsById", null);
        specs.put("offices", null);
        specs.put("officesForDropdown", null);
        specs.put("officesById", null);
        specs.put("charges", null);
        specs.put("funds", null);
        specs.put("code_values", null);
        specs.put("codes", null);
        specs.put("hooks", null);
        specs.put("tellers", null);
        specs.put("tfConfig", null);
        specs.put("userTFAccessToken", TWO_FACTOR_ACCESS_TOKEN_IDLE_TIMEOUT);
        SPECS = Collections.unmodifiableMap(specs);
    }

    private FineractCacheSpecs() {}

    public static Set<String> cacheNames() {
        return SPECS.keySet();
    }

    public static CaffeineCacheManager create() {
        return create(Ticker.systemTicker());
    }

    static CaffeineCacheManager create(final Ticker ticker) {
        final CaffeineCacheManager manager = new CaffeineCacheManager();
        // An empty (non-null) list switches dynamic cache creation off.
        manager.setCacheNames(Collections.emptyList());
        manager.setAllowNullValues(true);
        SPECS.forEach((name, idleTimeout) -> {
            final Caffeine<Object, Object> builder = Caffeine.newBuilder().maximumSize(DEFAULT_MAXIMUM_SIZE).ticker(ticker);
            if (idleTimeout != null) {
                builder.expireAfterAccess(idleTimeout);
            }
            manager.registerCustomCache(name, builder.build());
        });
        return manager;
    }
}
