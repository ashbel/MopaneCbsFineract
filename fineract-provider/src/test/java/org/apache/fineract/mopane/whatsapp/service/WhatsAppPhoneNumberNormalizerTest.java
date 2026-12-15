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
package org.apache.fineract.mopane.whatsapp.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class WhatsAppPhoneNumberNormalizerTest {

    private final WhatsAppPhoneNumberNormalizer normalizer = new WhatsAppPhoneNumberNormalizer();

    @Test
    public void localNumberWithLeadingZeroUsesDefaultCountryCode() {
        assertEquals("263771234567", this.normalizer.normalize("0771234567", "263"));
    }

    @Test
    public void alreadyInternationalNumberIsUnchanged() {
        assertEquals("263771234567", this.normalizer.normalize("+263771234567", "263"));
    }

    @Test
    public void spacesAndDashesAreRemoved() {
        assertEquals("263771234567", this.normalizer.normalize("077 123-4567", "263"));
    }

    @Test
    public void blankReturnsNull() {
        assertNull(this.normalizer.normalize("  ", "263"));
        assertNull(this.normalizer.normalize(null, "263"));
    }
}
