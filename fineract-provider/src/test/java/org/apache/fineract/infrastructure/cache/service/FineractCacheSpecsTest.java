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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.time.Duration;
import java.util.HashSet;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCacheManager;

public class FineractCacheSpecsTest {

    private final AtomicLong nanos = new AtomicLong();
    private CaffeineCacheManager manager;

    @Before
    public void setUp() {
        this.manager = FineractCacheSpecs.create(this.nanos::get);
    }

    @Test
    public void everyDeclaredCacheResolves() {
        assertEquals(new HashSet<>(FineractCacheSpecs.cacheNames()), new HashSet<>(this.manager.getCacheNames()));
        for (final String name : FineractCacheSpecs.cacheNames()) {
            assertNotNull(name, this.manager.getCache(name));
        }
    }

    @Test
    public void undeclaredCacheIsNotCreatedOnDemand() {
        assertNull(this.manager.getCache("noSuchCache"));
    }

    @Test
    public void putGetEvictAndClearRoundTrip() {
        final Cache cache = this.manager.getCache("codes");
        cache.put("a", "value");
        cache.put("b", null);

        assertEquals("value", cache.get("a").get());
        assertNotNull("null results are cached", cache.get("b"));
        assertNull(cache.get("b").get());

        cache.evict("a");
        assertNull(cache.get("a"));

        cache.clear();
        assertNull(cache.get("b"));
    }

    @Test
    public void twoFactorAccessTokenExpiresAfterTwoHoursIdle() {
        final Cache cache = this.manager.getCache("userTFAccessToken");
        cache.put("token", "t");

        advance(FineractCacheSpecs.TWO_FACTOR_ACCESS_TOKEN_IDLE_TIMEOUT.minusMinutes(1));
        assertNotNull("a hit inside the idle window resets the timer", cache.get("token"));

        advance(FineractCacheSpecs.TWO_FACTOR_ACCESS_TOKEN_IDLE_TIMEOUT.minusMinutes(1));
        assertNotNull(cache.get("token"));

        advance(FineractCacheSpecs.TWO_FACTOR_ACCESS_TOKEN_IDLE_TIMEOUT.plusSeconds(1));
        assertNull(cache.get("token"));
    }

    @Test
    public void referenceDataCachesDoNotExpire() {
        for (final String name : FineractCacheSpecs.cacheNames()) {
            if (!"userTFAccessToken".equals(name)) {
                this.manager.getCache(name).put("k", name);
            }
        }

        advance(Duration.ofDays(365));

        for (final String name : FineractCacheSpecs.cacheNames()) {
            if (!"userTFAccessToken".equals(name)) {
                assertNotNull(name, this.manager.getCache(name).get("k"));
            }
        }
    }

    private void advance(final Duration duration) {
        this.nanos.addAndGet(TimeUnit.NANOSECONDS.convert(duration));
    }
}
