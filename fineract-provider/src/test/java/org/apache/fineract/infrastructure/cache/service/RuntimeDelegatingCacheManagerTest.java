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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import org.apache.fineract.infrastructure.cache.CacheApiConstants;
import org.apache.fineract.infrastructure.cache.data.CacheData;
import org.apache.fineract.infrastructure.cache.domain.CacheType;
import org.junit.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.NoOpCache;
import org.springframework.test.util.ReflectionTestUtils;

public class RuntimeDelegatingCacheManagerTest {

    private final RuntimeDelegatingCacheManager manager = new RuntimeDelegatingCacheManager();

    @Test
    public void startsWithNoCache() {
        assertTrue(this.manager.getCache("codes") instanceof NoOpCache);
        assertEnabled(true, false);
    }

    @Test
    public void switchingToSingleNodeServesCaffeineCaches() {
        final Map<String, Object> changes = this.manager.switchToCache(false, CacheType.SINGLE_NODE);

        assertEquals(CacheType.SINGLE_NODE.getValue(), changes.get(CacheApiConstants.cacheTypeParameter));
        assertTrue(this.manager.getCache("codes") instanceof CaffeineCache);
        assertTrue(this.manager.getCacheNames().containsAll(FineractCacheSpecs.cacheNames()));
        assertEnabled(false, true);
    }

    @Test
    public void switchingToTheCurrentTypeReportsNoChange() {
        assertTrue(this.manager.switchToCache(true, CacheType.SINGLE_NODE).isEmpty());
        assertTrue(this.manager.switchToCache(false, CacheType.NO_CACHE).isEmpty());
    }

    @Test
    public void reEnablingSingleNodeStartsWithEmptyCaches() {
        this.manager.switchToCache(false, CacheType.SINGLE_NODE);
        this.manager.getCache("offices").put("k", "v");

        this.manager.switchToCache(true, CacheType.NO_CACHE);
        assertFalse(this.manager.getCache("offices") instanceof CaffeineCache);

        this.manager.switchToCache(false, CacheType.SINGLE_NODE);
        final Cache offices = this.manager.getCache("offices");
        assertNull(offices.get("k"));
    }

    private void assertEnabled(final boolean noCache, final boolean singleNode) {
        final Collection<CacheData> all = this.manager.retrieveAll();
        assertEquals(2, all.size());
        final Iterator<CacheData> it = all.iterator();
        assertEquals(noCache, ReflectionTestUtils.getField(it.next(), "enabled"));
        assertEquals(singleNode, ReflectionTestUtils.getField(it.next(), "enabled"));
    }
}
