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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class FineractBaseUrlProviderTest {

    @Test
    public void returnsConfiguredUrlWithTrailingSlash() {
        final FineractBaseUrlProvider provider = new FineractBaseUrlProvider(" https://cbs.example.com/fineract-provider/api/v1 ");
        assertTrue(provider.isConfigured());
        assertEquals("https://cbs.example.com/fineract-provider/api/v1/", provider.getBaseUrl());
    }

    @Test
    public void keepsExistingTrailingSlash() {
        assertEquals("http://localhost:8080/fineract-provider/api/v1/",
                new FineractBaseUrlProvider("http://localhost:8080/fineract-provider/api/v1/").getBaseUrl());
    }

    @Test
    public void unsetUrlFailsClearlyWhenUsed() {
        for (final String unset : new String[] { null, "", "   " }) {
            final FineractBaseUrlProvider provider = new FineractBaseUrlProvider(unset);
            assertFalse(provider.isConfigured());
            try {
                provider.getBaseUrl();
                fail("expected IllegalStateException for " + unset);
            } catch (final IllegalStateException e) {
                assertTrue(e.getMessage().contains(FineractBaseUrlProvider.PROPERTY));
                assertTrue(e.getMessage().contains(FineractBaseUrlProvider.ENV_VARIABLE));
            }
        }
    }

    @Test
    public void rejectsValuesThatAreNotAbsoluteHttpUrls() {
        for (final String bad : new String[] { "cbs.example.com/api/v1", "/fineract-provider/api/v1/", "ftp://cbs.example.com/",
                "https://cbs.example.com/api/v1/?x=1", "https://cbs.example.com/api v1", "javascript:alert(1)" }) {
            try {
                new FineractBaseUrlProvider(bad);
                fail("expected IllegalArgumentException for " + bad);
            } catch (final IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains(FineractBaseUrlProvider.PROPERTY));
            }
        }
    }
}
