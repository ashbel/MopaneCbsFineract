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

import org.apache.fineract.infrastructure.cache.domain.CacheType;
import org.apache.fineract.infrastructure.configuration.domain.ConfigurationDomainService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Applies the persisted cache type (c_cache) to the {@link RuntimeDelegatingCacheManager} once per
 * JVM.
 *
 * The setting lives in a tenant database, so it can only be read once a tenant is bound to the
 * thread. The security filters therefore call {@link #initializeIfNeeded()} after they have set
 * the tenant. This replaces the unsynchronised {@code static boolean firstRequestProcessed} flags
 * the filters used to keep: the work runs once even under concurrent first requests, and is
 * retried on the next request if it fails.
 */
@Component
public class CacheTypeInitializer {

    private final ConfigurationDomainService configurationDomainService;
    private final CacheWritePlatformService cacheWritePlatformService;
    private volatile boolean initialized = false;

    @Autowired
    public CacheTypeInitializer(final ConfigurationDomainService configurationDomainService,
            final CacheWritePlatformService cacheWritePlatformService) {
        this.configurationDomainService = configurationDomainService;
        this.cacheWritePlatformService = cacheWritePlatformService;
    }

    /**
     * Must be called with a tenant set in
     * {@link org.apache.fineract.infrastructure.core.service.ThreadLocalContextUtil}.
     */
    public void initializeIfNeeded() {
        if (this.initialized) { return; }
        synchronized (this) {
            if (this.initialized) { return; }
            if (this.configurationDomainService.isEhcacheEnabled()) {
                this.cacheWritePlatformService.switchToCache(CacheType.SINGLE_NODE);
            } else {
                this.cacheWritePlatformService.switchToCache(CacheType.NO_CACHE);
            }
            this.initialized = true;
        }
    }

    public boolean isInitialized() {
        return this.initialized;
    }
}
