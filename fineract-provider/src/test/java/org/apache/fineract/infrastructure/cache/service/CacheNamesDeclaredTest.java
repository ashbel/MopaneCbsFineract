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

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;

/**
 * Every cache name used by a caching annotation must be declared in {@link FineractCacheSpecs}; otherwise the
 * single node cache throws "Cannot find cache named ..." at runtime.
 */
public class CacheNamesDeclaredTest {

    @Test
    public void everyAnnotatedCacheNameIsDeclared() throws ClassNotFoundException {
        final ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        // @Service and @Repository are meta-annotated with @Component.
        scanner.addIncludeFilter(new AnnotationTypeFilter(Component.class));

        final TreeMap<String, String> usedBy = new TreeMap<>();
        final ClassLoader loader = getClass().getClassLoader();
        for (final BeanDefinition candidate : scanner.findCandidateComponents("org.apache.fineract")) {
            final Class<?> type = Class.forName(candidate.getBeanClassName(), false, loader);
            for (final Method method : type.getDeclaredMethods()) {
                final String where = type.getSimpleName() + "." + method.getName();
                collect(usedBy, where, method.getAnnotation(Cacheable.class));
                collect(usedBy, where, method.getAnnotation(CacheEvict.class));
                collect(usedBy, where, method.getAnnotation(CachePut.class));
                final Caching caching = method.getAnnotation(Caching.class);
                if (caching != null) {
                    Arrays.stream(caching.cacheable()).forEach(a -> collect(usedBy, where, a));
                    Arrays.stream(caching.evict()).forEach(a -> collect(usedBy, where, a));
                    Arrays.stream(caching.put()).forEach(a -> collect(usedBy, where, a));
                }
            }
        }

        assertFalse("the scan found no caching annotations", usedBy.isEmpty());
        final Set<String> undeclared = new TreeSet<>(usedBy.keySet());
        undeclared.removeAll(FineractCacheSpecs.cacheNames());
        final TreeMap<String, String> offenders = new TreeMap<>(usedBy);
        offenders.keySet().retainAll(undeclared);
        assertTrue("caches used but not declared in FineractCacheSpecs: " + offenders, undeclared.isEmpty());
    }

    private static void collect(final TreeMap<String, String> usedBy, final String where, final Cacheable a) {
        if (a != null) {
            names(usedBy, where, a.value(), a.cacheNames());
        }
    }

    private static void collect(final TreeMap<String, String> usedBy, final String where, final CacheEvict a) {
        if (a != null) {
            names(usedBy, where, a.value(), a.cacheNames());
        }
    }

    private static void collect(final TreeMap<String, String> usedBy, final String where, final CachePut a) {
        if (a != null) {
            names(usedBy, where, a.value(), a.cacheNames());
        }
    }

    private static void names(final TreeMap<String, String> usedBy, final String where, final String[]... arrays) {
        for (final String[] array : arrays) {
            for (final String name : array) {
                usedBy.putIfAbsent(name, where);
            }
        }
    }
}
