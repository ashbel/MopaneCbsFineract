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

import java.time.LocalDate;
import java.util.Locale;
import org.joda.time.format.DateTimeFormat;

import org.junit.Test;

/** {@link UserDateFormat} writes dates into messages exactly as the Joda formatters it replaces did. */
public class UserDateFormatTest {

    private static final LocalDate LEAP_DAY = LocalDate.of(2016, 2, 29);

    @Test
    public void formatsWithTheRequestPatternAndLocale() {
        assertEquals("29 February 2016", UserDateFormat.of("dd MMMM yyyy", Locale.ENGLISH).format(LEAP_DAY));
        assertEquals("29 février 2016", UserDateFormat.of("dd MMMM yyyy", Locale.FRENCH).format(LEAP_DAY));
        for (final Locale locale : new Locale[] { Locale.ENGLISH, Locale.UK, Locale.FRENCH, null }) {
            final UserDateFormat format = UserDateFormat.of("dd MMM yyyy", locale);
            // the same text Joda printed for the request's pattern and locale
            assertEquals(String.valueOf(locale),
                    new org.joda.time.LocalDate(LEAP_DAY.getYear(), LEAP_DAY.getMonthValue(), LEAP_DAY.getDayOfMonth()).toString(DateTimeFormat.forPattern("dd MMM yyyy").withLocale(locale)),
                    format.format(LEAP_DAY));
        }
    }

    @Test
    public void withoutAPatternFormatsAsIso() {
        assertEquals("2016-02-29", UserDateFormat.iso().format(LEAP_DAY));
        assertEquals("2016-02-29", UserDateFormat.of(null, Locale.ENGLISH).format(LEAP_DAY));
    }
}
