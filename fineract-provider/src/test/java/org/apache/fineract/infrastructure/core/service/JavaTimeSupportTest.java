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
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.TimeZone;

import org.apache.fineract.infrastructure.core.domain.JdbcSupport;
import org.apache.fineract.infrastructure.core.serialization.GoogleGsonSerializerHelper;
import org.junit.Test;

import com.google.gson.Gson;

/**
 * The pieces code needs to move from Joda-Time to java.time one module at a time: API responses, error bodies,
 * stored dates and "today" must come out exactly as they did with Joda.
 */
public class JavaTimeSupportTest {

    @SuppressWarnings("unused")
    private static final class Dates {

        private final org.joda.time.LocalDate jodaDate;
        private final java.time.LocalDate javaDate;
        private final org.joda.time.MonthDay jodaMonthDay;
        private final java.time.MonthDay javaMonthDay;

        Dates(final int year, final int month, final int day) {
            this.jodaDate = new org.joda.time.LocalDate(year, month, day);
            this.javaDate = java.time.LocalDate.of(year, month, day);
            this.jodaMonthDay = new org.joda.time.MonthDay(month, day);
            this.javaMonthDay = java.time.MonthDay.of(month, day);
        }
    }

    private final GoogleGsonSerializerHelper helper = new GoogleGsonSerializerHelper();

    @Test
    public void apiResponsesWriteJavaTimeDatesLikeJoda() {
        for (final Gson gson : new Gson[] { this.helper.createGsonBuilder(false),
                this.helper.createGsonBuilderForPartialResponseFiltering(false,
                        new HashSet<>(Arrays.asList("jodaDate", "javaDate", "jodaMonthDay", "javaMonthDay"))),
                this.helper.createGsonBuilderWithParameterExclusionSerializationStrategy(Collections.<String> emptySet(), false,
                        Collections.<String> emptySet()) }) {
            final String json = gson.toJson(new Dates(2016, 2, 29));
            assertEquals("{\"jodaDate\":[2016,2,29],\"javaDate\":[2016,2,29],\"jodaMonthDay\":[2,29],\"javaMonthDay\":[2,29]}", json);
        }
    }

    @Test
    public void convertsBothWaysAtModuleBoundaries() {
        final java.time.LocalDate javaDate = java.time.LocalDate.of(1582, 10, 15);
        assertEquals(new org.joda.time.LocalDate(1582, 10, 15), DateUtils.toJodaLocalDate(javaDate));
        assertEquals(javaDate, DateUtils.toJavaLocalDate(DateUtils.toJodaLocalDate(javaDate)));
        assertNull(DateUtils.toJavaLocalDate(null));
        assertNull(DateUtils.toJodaLocalDate(null));
    }

    @Test
    public void storesTheSameInstantAsJodaToDate() {
        final TimeZone original = TimeZone.getDefault();
        try {
            // a zone with a DST change at midnight, where "start of day" is not 00:00
            for (final String zone : new String[] { "UTC", "Asia/Kolkata", "America/Sao_Paulo" }) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                org.joda.time.DateTimeZone.setDefault(org.joda.time.DateTimeZone.forID(zone));
                for (final java.time.LocalDate day : new java.time.LocalDate[] { java.time.LocalDate.of(2018, 11, 4),
                        java.time.LocalDate.of(2026, 12, 16) }) {
                    assertEquals(zone + " " + day, DateUtils.toJodaLocalDate(day).toDate(), DateUtils.toDateAtStartOfDay(day));
                }
            }
        } finally {
            TimeZone.setDefault(original);
            org.joda.time.DateTimeZone.setDefault(org.joda.time.DateTimeZone.forTimeZone(original));
        }
        assertNull(DateUtils.toDateAtStartOfDay(null));
    }

    @Test
    public void readsDateColumnsLikeJoda() throws Exception {
        final ResultSet rs = mock(ResultSet.class);
        when(rs.getDate("joiningDate")).thenReturn(java.sql.Date.valueOf("2016-02-29"));
        assertEquals(java.time.LocalDate.of(2016, 2, 29), JdbcSupport.getJavaLocalDate(rs, "joiningDate"));
        assertEquals(DateUtils.toJavaLocalDate(JdbcSupport.getLocalDate(rs, "joiningDate")), JdbcSupport.getJavaLocalDate(rs, "joiningDate"));

        when(rs.getDate("missing")).thenReturn(null);
        assertNull(JdbcSupport.getJavaLocalDate(rs, "missing"));
    }
}
