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
package org.apache.fineract.infrastructure.security.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Fineract permissions are plain codes such as ALL_FUNCTIONS, and @PreAuthorize checks name them with hasAnyRole.
 * Spring Security 4+ prefixes hasAnyRole with ROLE_ by default, so since the upgrade those checks denied everyone,
 * the superuser included: 403 on document and image uploads, bulk imports and datatable registration.
 */
public class MethodSecurityContextTest {

    /** Guarded the same way as DocumentWritePlatformService.createDocument. */
    public static class GuardedService {

        @PreAuthorize(value = "hasAnyRole('ALL_FUNCTIONS', 'CREATE_DOCUMENT')")
        public String createDocument() {
            return "created";
        }
    }

    private static GenericXmlApplicationContext context;

    @BeforeClass
    public static void loadMethodSecurity() {
        context = new GenericXmlApplicationContext();
        context.load("classpath:META-INF/spring/methodSecurityContext.xml");
        context.registerBean(GuardedService.class);
        context.refresh();
    }

    @AfterClass
    public static void close() {
        context.close();
    }

    @After
    public void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    public void superuserPermissionIsEnough() {
        loginWith("ALL_FUNCTIONS");

        assertEquals("created", context.getBean(GuardedService.class).createDocument());
    }

    @Test
    public void specificPermissionIsEnough() {
        loginWith("CREATE_DOCUMENT");

        assertEquals("created", context.getBean(GuardedService.class).createDocument());
    }

    @Test
    public void otherPermissionsAreDenied() {
        loginWith("READ_CLIENT");

        try {
            context.getBean(GuardedService.class).createDocument();
            fail("READ_CLIENT must not create documents");
        } catch (final AccessDeniedException expected) {
            // the guard still applies
        }
    }

    private static void loginWith(final String permission) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("user", null, AuthorityUtils.createAuthorityList(permission)));
    }
}
