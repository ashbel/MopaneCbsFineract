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
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Random;
import java.util.TimeZone;

import org.apache.fineract.infrastructure.core.domain.FineractPlatformTenant;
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
        private final org.joda.time.DateTime jodaDateTime;
        private final java.time.Instant javaInstant;

        Dates(final int year, final int month, final int day) {
            this.jodaDate = new org.joda.time.LocalDate(year, month, day);
            this.javaDate = java.time.LocalDate.of(year, month, day);
            this.jodaMonthDay = new org.joda.time.MonthDay(month, day);
            this.javaMonthDay = java.time.MonthDay.of(month, day);
            this.jodaDateTime = new org.joda.time.DateTime(1456741234567L);
            this.javaInstant = java.time.Instant.ofEpochMilli(1456741234567L);
        }
    }

    private final GoogleGsonSerializerHelper helper = new GoogleGsonSerializerHelper();

    @Test
    public void apiResponsesWriteJavaTimeDatesLikeJoda() {
        for (final Gson gson : new Gson[] { this.helper.createGsonBuilder(false),
                this.helper.createGsonBuilderForPartialResponseFiltering(false,
                        new HashSet<>(Arrays.asList("jodaDate", "javaDate", "jodaMonthDay", "javaMonthDay", "jodaDateTime",
                                "javaInstant"))),
                this.helper.createGsonBuilderWithParameterExclusionSerializationStrategy(Collections.<String> emptySet(), false,
                        Collections.<String> emptySet()) }) {
            final String json = gson.toJson(new Dates(2016, 2, 29));
            assertEquals("{\"jodaDate\":[2016,2,29],\"javaDate\":[2016,2,29],\"jodaMonthDay\":[2,29],\"javaMonthDay\":[2,29],"
                    + "\"jodaDateTime\":1456741234567,\"javaInstant\":1456741234567}", json);
        }
    }

    @Test
    public void convertsBothWaysAtModuleBoundaries() {
        final java.time.LocalDate javaDate = java.time.LocalDate.of(1582, 10, 15);
        assertEquals(new org.joda.time.LocalDate(1582, 10, 15), DateUtils.toJodaLocalDate(javaDate));
        assertEquals(javaDate, DateUtils.toJavaLocalDate(DateUtils.toJodaLocalDate(javaDate)));
        assertNull(DateUtils.toJavaLocalDate((org.joda.time.LocalDate) null));
        assertNull(DateUtils.toJodaLocalDate(null));
    }

    @Test
    public void convertsDateTimesLikeJoda() {
        final Random random = new Random(42);
        for (int i = 0; i < 1000; i++) {
            final org.joda.time.LocalDateTime joda = new org.joda.time.LocalDateTime(1900 + random.nextInt(250), 1 + random.nextInt(12),
                    1 + random.nextInt(28), random.nextInt(24), random.nextInt(60), random.nextInt(60), random.nextInt(1000));
            final java.time.LocalDateTime converted = DateUtils.toJavaLocalDateTime(joda);
            assertEquals(joda.toString(), converted.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS")));
        }
        assertNull(DateUtils.toJavaLocalDateTime((org.joda.time.LocalDateTime) null));
    }

    @Test
    public void tenantNowIsInTheTenantsZone() {
        final FineractPlatformTenant original = ThreadLocalContextUtil.getTenant();
        try {
            // a zone 14 hours ahead of UTC, so its clock differs from the server's wherever this runs
            ThreadLocalContextUtil.setTenant(new FineractPlatformTenant(1L, "default", "default", "Pacific/Kiritimati", null));
            final java.time.LocalDateTime now = DateUtils.getJavaLocalDateTimeOfTenant();
            final org.joda.time.LocalDateTime joda = DateUtils.getLocalDateTimeOfTenant();
            final long apartMillis = java.time.Duration.between(now, DateUtils.toJavaLocalDateTime(joda)).abs().toMillis();
            assertTrue("java.time " + now + " joda " + joda, apartMillis < 5000);
        } finally {
            if (original == null) {
                ThreadLocalContextUtil.clearTenant();
            } else {
                ThreadLocalContextUtil.setTenant(original);
            }
        }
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
    public void bridgeDatesOfEitherKindStartTheSameDay() {
        final java.time.LocalDate day = java.time.LocalDate.of(2016, 2, 29);
        assertEquals(new org.joda.time.LocalDate(2016, 2, 29).toDate(), DateUtils.bridgeDateAtStartOfDay(day));
        assertEquals(new org.joda.time.LocalDate(2016, 2, 29).toDate(),
                DateUtils.bridgeDateAtStartOfDay(new org.joda.time.LocalDate(2016, 2, 29)));
        assertNull(DateUtils.bridgeDateAtStartOfDay(null));
    }

    @Test
    public void convertsMonthDaysBothWays() {
        for (final int[] md : new int[][] { { 2, 29 }, { 1, 1 }, { 12, 31 }, { 4, 30 } }) {
            final org.joda.time.MonthDay joda = new org.joda.time.MonthDay(md[0], md[1]);
            final java.time.MonthDay javaTime = java.time.MonthDay.of(md[0], md[1]);
            assertEquals(javaTime, DateUtils.toJavaMonthDay(joda));
            assertEquals(joda, DateUtils.toJodaMonthDay(javaTime));
        }
        assertNull(DateUtils.toJavaMonthDay(null));
        assertNull(DateUtils.toJodaMonthDay(null));
    }

    @Test
    public void parsesAddressAndDeviceDatesLikeJoda() {
        assertEquals(java.time.LocalDate.of(2016, 3, 1), DateUtils.parseJavaLocalDate("2016-3-1", "yyyy-MM-dd", java.util.Locale.ENGLISH));
        assertEquals(java.time.LocalDate.of(2016, 2, 29), DateUtils.parseJavaLocalDate("2016-02-29", "yyyy-MM-dd", java.util.Locale.ENGLISH));
        try {
            DateUtils.parseJavaLocalDate("29 February 2016", "yyyy-MM-dd", java.util.Locale.ENGLISH);
            org.junit.Assert.fail("expected the text to be refused");
        } catch (IllegalArgumentException expected) {
            // as Joda did
        }
        for (final String text : new String[] { "2016-03-01", "2016-03-01T10:15", "2016-03-01T10:15:30.250", "2016-061" }) {
            assertEquals(text, DateUtils.toJavaLocalDateTime(org.joda.time.LocalDateTime.parse(text)), DateUtils.parseJavaIsoLocalDateTime(text));
        }
    }

    @Test
    public void weekDaysKeepTheirNumbers() {
        assertEquals(org.joda.time.DateTimeConstants.MONDAY, org.apache.fineract.portfolio.common.domain.DayOfWeekType.MONDAY.getValue().intValue());
        assertEquals(org.joda.time.DateTimeConstants.SUNDAY, org.apache.fineract.portfolio.common.domain.DayOfWeekType.SUNDAY.getValue().intValue());
        for (final org.apache.fineract.portfolio.common.domain.DayOfWeekType day : org.apache.fineract.portfolio.common.domain.DayOfWeekType.values()) {
            assertEquals(day, org.apache.fineract.portfolio.common.domain.DayOfWeekType.fromInt(day.getValue()));
        }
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

    @Test
    public void readsTimestampColumnsLikeJoda() throws Exception {
        final ResultSet rs = mock(ResultSet.class);
        when(rs.getTimestamp("lastRun")).thenReturn(new Timestamp(1456741234567L));
        assertEquals(JdbcSupport.getDateTime(rs, "lastRun").getMillis(), JdbcSupport.getInstant(rs, "lastRun").toEpochMilli());

        when(rs.getTimestamp("missing")).thenReturn(null);
        assertNull(JdbcSupport.getInstant(rs, "missing"));
    }

    @Test
    public void readsDateFieldsLikeJoda() {
        final TimeZone original = TimeZone.getDefault();
        try {
            for (final String zone : new String[] { "UTC", "Asia/Kolkata", "America/Sao_Paulo", "Pacific/Kiritimati" }) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                org.joda.time.DateTimeZone.setDefault(org.joda.time.DateTimeZone.forID(zone));
                for (final java.util.Date date : new java.util.Date[] { new java.util.Date(1541300400000L), // 2018-11-04T03:00Z
                        new java.util.Date(1781650000000L), java.sql.Date.valueOf("2016-02-29"),
                        DateUtils.toDateAtStartOfDay(java.time.LocalDate.of(2018, 11, 4)) }) {
                    assertEquals(zone + " " + date, DateUtils.toJavaLocalDate(org.joda.time.LocalDate.fromDateFields(date)),
                            DateUtils.toJavaLocalDate(date));
                }
            }
        } finally {
            TimeZone.setDefault(original);
            org.joda.time.DateTimeZone.setDefault(org.joda.time.DateTimeZone.forTimeZone(original));
        }
        assertNull(DateUtils.toJavaLocalDate((java.util.Date) null));
    }

    /**
     * Joda counts 31 January to 29 February as a month; {@code ChronoUnit.MONTHS} does not. Code that moves to java.time
     * counts with {@link DateUtils#monthsBetween} and {@link DateUtils#yearsBetween} so schedules don't shift.
     */
    @Test
    public void countsMonthsAndYearsLikeJoda() {
        final java.time.LocalDate jan31 = java.time.LocalDate.of(2020, 1, 31);
        assertEquals(0, java.time.temporal.ChronoUnit.MONTHS.between(jan31, java.time.LocalDate.of(2020, 2, 29)));
        assertEquals(1, DateUtils.monthsBetween(jan31, java.time.LocalDate.of(2020, 2, 29)));
        assertEquals(1, DateUtils.yearsBetween(java.time.LocalDate.of(2020, 2, 29), java.time.LocalDate.of(2021, 2, 28)));

        final Random random = new Random(20261216L);
        final java.time.LocalDate base = java.time.LocalDate.of(2015, 1, 1);
        for (int i = 0; i < 20000; i++) {
            // month ends half the time, where the two libraries differ
            java.time.LocalDate start = base.plusDays(random.nextInt(4000));
            java.time.LocalDate end = base.plusDays(random.nextInt(4000));
            if (random.nextBoolean()) {
                start = start.withDayOfMonth(start.lengthOfMonth() - random.nextInt(3));
                end = end.withDayOfMonth(end.lengthOfMonth() - random.nextInt(3));
            }
            final org.joda.time.LocalDate jodaStart = DateUtils.toJodaLocalDate(start);
            final org.joda.time.LocalDate jodaEnd = DateUtils.toJodaLocalDate(end);
            assertEquals(start + " to " + end, org.joda.time.Months.monthsBetween(jodaStart, jodaEnd).getMonths(),
                    DateUtils.monthsBetween(start, end));
            assertEquals(start + " to " + end, org.joda.time.Years.yearsBetween(jodaStart, jodaEnd).getYears(),
                    DateUtils.yearsBetween(start, end));
        }
    }

    @Test
    public void readsAndStoresDateTimeColumnsLikeJoda() {
        final TimeZone original = TimeZone.getDefault();
        try {
            for (final String zone : new String[] { "UTC", "Asia/Kolkata", "America/Sao_Paulo" }) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                org.joda.time.DateTimeZone.setDefault(org.joda.time.DateTimeZone.forID(zone));
                final Random random = new Random(7);
                for (int i = 0; i < 1000; i++) {
                    // 1970 to 2096: before standard time zones the JDK's own Date and Joda disagree on local mean time
                    final java.util.Date date = new java.util.Date(Math.abs(random.nextLong() % 4_000_000_000_000L));
                    final java.time.LocalDateTime read = DateUtils.toJavaLocalDateTime(date);
                    assertEquals(zone + " " + date.getTime(), new org.joda.time.LocalDateTime(date), toJoda(read));
                    assertEquals(zone + " " + read, toJoda(read).toDate(), DateUtils.toDate(read));
                    // what JPA hands back for a TIMESTAMP column
                    assertEquals(read, DateUtils.toJavaLocalDateTime(new Timestamp(date.getTime())));
                }
            }
        } finally {
            TimeZone.setDefault(original);
            org.joda.time.DateTimeZone.setDefault(org.joda.time.DateTimeZone.forTimeZone(original));
        }
        assertNull(DateUtils.toJavaLocalDateTime((java.util.Date) null));
        assertNull(DateUtils.toDate((java.time.LocalDateTime) null));
    }

    @Test
    public void parsesAndFormatsUserPatternsLikeJoda() {
        // Joda reads a one-digit hour against "HH"; java.time's own parser would reject it
        assertEquals(java.time.LocalDateTime.of(2026, 12, 20, 9, 5, 7),
                DateUtils.parseJavaLocalDateTime("20 December 2026 9:05:07", "dd MMMM yyyy HH:mm:ss", java.util.Locale.ENGLISH));
        assertEquals(java.time.LocalDateTime.of(2026, 12, 5, 0, 0),
                DateUtils.parseJavaLocalDateTime("5 décembre 2026", "dd MMMM yyyy", java.util.Locale.FRENCH));
        try {
            DateUtils.parseJavaLocalDateTime("32 December 2026 01:00:00", "dd MMMM yyyy HH:mm:ss", java.util.Locale.ENGLISH);
            org.junit.Assert.fail("a day that does not exist must not parse");
        } catch (final IllegalArgumentException expected) {
            // the validators turn this into validation.msg.<resource>.dateFormat.invalid.date.format
        }
        assertEquals("05 December 2026",
                DateUtils.formatJavaLocalDate(java.time.LocalDate.of(2026, 12, 5), "dd MMMM yyyy", java.util.Locale.ENGLISH));
        assertEquals("05 décembre 2026",
                DateUtils.formatJavaLocalDate(java.time.LocalDate.of(2026, 12, 5), "dd MMMM yyyy", java.util.Locale.FRENCH));
    }

    private static org.joda.time.LocalDateTime toJoda(final java.time.LocalDateTime dateTime) {
        return new org.joda.time.LocalDateTime(dateTime.getYear(), dateTime.getMonthValue(), dateTime.getDayOfMonth(),
                dateTime.getHour(), dateTime.getMinute(), dateTime.getSecond(), dateTime.getNano() / 1_000_000);
    }
}
