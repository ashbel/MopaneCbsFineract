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
package org.apache.fineract.infrastructure.security.filter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.FilterChain;

import org.apache.fineract.infrastructure.cache.service.CacheTypeInitializer;
import org.apache.fineract.infrastructure.core.domain.FineractPlatformTenant;
import org.apache.fineract.infrastructure.core.serialization.ToApiJsonSerializer;
import org.apache.fineract.infrastructure.core.service.ThreadLocalContextUtil;
import org.apache.fineract.infrastructure.security.data.PlatformRequestLog;
import org.apache.fineract.infrastructure.security.service.BasicAuthTenantDetailsService;
import org.apache.fineract.notification.service.NotificationReadPlatformService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * ARC-07: the tenant filters must not derive anything global from a request. The first request's
 * Host used to become the {@code baseUrl} system property that hooks send to external systems.
 */
public class TenantFiltersBaseUrlTest {

    private final BasicAuthTenantDetailsService tenantDetailsService = mock(BasicAuthTenantDetailsService.class);
    @SuppressWarnings("unchecked")
    private final ToApiJsonSerializer<PlatformRequestLog> serializer = mock(ToApiJsonSerializer.class);
    private final CacheTypeInitializer cacheTypeInitializer = mock(CacheTypeInitializer.class);

    @Before
    public void setUp() {
        System.clearProperty("baseUrl");
        when(this.tenantDetailsService.loadTenantById(eq("default"), anyBoolean()))
                .thenReturn(new FineractPlatformTenant(1L, "default", "Default", "UTC", null));
    }

    @After
    public void tearDown() {
        System.clearProperty("baseUrl");
        ThreadLocalContextUtil.clearTenant();
    }

    @Test
    public void basicAuthFilterDoesNotTakeBaseUrlFromRequestHost() throws Exception {
        final TenantAwareBasicAuthenticationFilter filter = new TenantAwareBasicAuthenticationFilter(mock(AuthenticationManager.class),
                mock(AuthenticationEntryPoint.class), this.tenantDetailsService, this.serializer, this.cacheTypeInitializer,
                mock(NotificationReadPlatformService.class));

        final FilterChain chain1 = mock(FilterChain.class);
        final MockHttpServletResponse response1 = new MockHttpServletResponse();
        filter.doFilter(request("attacker.example", "/api/v1"), response1, chain1);
        final FilterChain chain2 = mock(FilterChain.class);
        filter.doFilter(request("other.example", "/api/v1"), new MockHttpServletResponse(), chain2);

        assertEquals(200, response1.getStatus());
        verify(chain1).doFilter(any(), any());
        verify(chain2).doFilter(any(), any());
        assertNull(System.getProperty("baseUrl"));
        verify(this.cacheTypeInitializer, times(2)).initializeIfNeeded();
    }

    @Test
    public void oauthTenantFilterDoesNotTakeBaseUrlFromRequestHost() throws Exception {
        final TenantAwareTenantIdentifierFilter filter = new TenantAwareTenantIdentifierFilter(this.tenantDetailsService, this.serializer,
                this.cacheTypeInitializer);

        final FilterChain chain = mock(FilterChain.class);
        filter.doFilter(request("attacker.example", null), new MockHttpServletResponse(), chain);

        verify(chain).doFilter(any(), any());
        assertNull(System.getProperty("baseUrl"));
        verify(this.cacheTypeInitializer).initializeIfNeeded();
    }

    private static MockHttpServletRequest request(final String host, final String servletPath) {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/fineract-provider/api/v1/clients");
        request.setScheme("https");
        request.setServerName(host);
        request.setServerPort(443);
        request.addHeader("Host", host);
        request.setContextPath("/fineract-provider");
        if (servletPath != null) {
            request.setServletPath(servletPath);
            request.setPathInfo("/clients");
        }
        request.addHeader("Fineract-Platform-TenantId", "default");
        return request;
    }
}
