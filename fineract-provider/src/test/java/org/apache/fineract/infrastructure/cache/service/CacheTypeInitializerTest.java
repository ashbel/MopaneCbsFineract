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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.fineract.infrastructure.cache.domain.CacheType;
import org.apache.fineract.infrastructure.configuration.domain.ConfigurationDomainService;
import org.junit.Test;

public class CacheTypeInitializerTest {

    private final ConfigurationDomainService configurationDomainService = mock(ConfigurationDomainService.class);
    private final CacheWritePlatformService cacheWritePlatformService = mock(CacheWritePlatformService.class);
    private final CacheTypeInitializer initializer = new CacheTypeInitializer(this.configurationDomainService,
            this.cacheWritePlatformService);

    @Test
    public void appliesPersistedCacheTypeOnlyOnce() {
        when(this.configurationDomainService.isEhcacheEnabled()).thenReturn(true);

        this.initializer.initializeIfNeeded();
        this.initializer.initializeIfNeeded();
        this.initializer.initializeIfNeeded();

        assertTrue(this.initializer.isInitialized());
        verify(this.cacheWritePlatformService, times(1)).switchToCache(CacheType.SINGLE_NODE);
    }

    @Test
    public void switchesToNoCacheWhenCachingIsDisabled() {
        when(this.configurationDomainService.isEhcacheEnabled()).thenReturn(false);

        this.initializer.initializeIfNeeded();

        verify(this.cacheWritePlatformService, times(1)).switchToCache(CacheType.NO_CACHE);
    }

    @Test
    public void concurrentFirstRequestsInitializeOnce() throws Exception {
        when(this.configurationDomainService.isEhcacheEnabled()).thenReturn(true);
        final int threads = 16;
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        final CountDownLatch start = new CountDownLatch(1);
        try {
            final List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    this.initializer.initializeIfNeeded();
                    return null;
                }));
            }
            start.countDown();
            for (final Future<?> f : futures) {
                f.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        verify(this.cacheWritePlatformService, times(1)).switchToCache(CacheType.SINGLE_NODE);
    }

    @Test
    public void failedInitializationIsRetriedOnNextRequest() {
        when(this.configurationDomainService.isEhcacheEnabled()).thenThrow(new IllegalStateException("db down")).thenReturn(false);

        try {
            this.initializer.initializeIfNeeded();
            fail("expected the failure to propagate");
        } catch (final IllegalStateException expected) {
            // first request sees the failure
        }
        assertFalse(this.initializer.isInitialized());

        this.initializer.initializeIfNeeded();

        assertTrue(this.initializer.isInitialized());
        verify(this.cacheWritePlatformService, times(1)).switchToCache(CacheType.NO_CACHE);
    }
}
