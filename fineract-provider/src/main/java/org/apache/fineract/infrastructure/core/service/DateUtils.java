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

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import org.apache.fineract.infrastructure.core.domain.FineractPlatformTenant;

public class DateUtils {

    public static TimeZone getTimeZoneOfTenant() {
        final FineractPlatformTenant tenant = ThreadLocalContextUtil.getTenant();
        TimeZone zone = null;
        if (tenant != null) {
            zone = TimeZone.getTimeZone(tenant.getTimezoneId());
        }
        return zone;
    }

    /** The tenant's zone, or the server's when no tenant is set. */
    private static ZoneId zoneOfTenant() {
        final TimeZone zone = getTimeZoneOfTenant();
        return zone == null ? ZoneId.systemDefault() : zone.toZoneId();
    }

    /** The start of the tenant's today in the server's zone, as entities with {@code java.util.Date} columns store it. */
    public static Date getDateOfTenant() {
        return toDateAtStartOfDay(getJavaLocalDateOfTenant());
    }

    /** The tenant's today. */
    public static LocalDate getJavaLocalDateOfTenant() {
        return LocalDate.now(zoneOfTenant());
    }

    /** The tenant's current date and time. */
    public static LocalDateTime getJavaLocalDateTimeOfTenant() {
        return LocalDateTime.now(zoneOfTenant());
    }

    /**
     * The start of the given day in the server's zone, as entities with {@code java.util.Date} date columns store it:
     * the same instant Joda's {@code LocalDate.toDate()} gave.
     */
    public static Date toDateAtStartOfDay(final LocalDate date) {
        return date == null ? null : Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /**
     * {@link #toDateAtStartOfDay(LocalDate)} for a date handed over untyped, as the accounting bridge maps do.
     */
    public static Date bridgeDateAtStartOfDay(final Object date) {
        if (date == null) { return null; }
        if (date instanceof LocalDate) { return toDateAtStartOfDay((LocalDate) date); }
        throw new IllegalArgumentException("Not a date: " + date.getClass().getName());
    }

    /**
     * The calendar day a {@code java.util.Date} date column holds, read in the server's zone: the same day Joda's
     * {@code LocalDate.fromDateFields} gave. Handles the {@code java.sql.Date} values JPA loads.
     */
    public static LocalDate toJavaLocalDate(final Date date) {
        if (date == null) { return null; }
        if (date instanceof java.sql.Date) { return ((java.sql.Date) date).toLocalDate(); }
        return LocalDate.ofInstant(date.toInstant(), ZoneId.systemDefault());
    }

    /**
     * {@link #toJavaLocalDate(Date)} for code that relied on Joda's {@code new LocalDate(date)} reading a null date as
     * today: a null date gives the tenant's today.
     */
    public static LocalDate toJavaLocalDateOrToday(final Date date) {
        return date == null ? getJavaLocalDateOfTenant() : toJavaLocalDate(date);
    }

    /**
     * Whole months from {@code start} to {@code end}, counted the way Joda's {@code Months.monthsBetween} counted them:
     * a month ends on the same day-of-month or, when the month is shorter, on its last day. So 31 January to
     * 29 February is one month here, where {@code ChronoUnit.MONTHS} says none. When {@code end} is before
     * {@code start} the count is the forward count from {@code end} to {@code start}, negated, as in Joda.
     */
    public static int monthsBetween(final LocalDate start, final LocalDate end) {
        if (end.isBefore(start)) { return -monthsBetween(end, start); }
        long months = java.time.temporal.ChronoUnit.MONTHS.between(start, end);
        while (!start.plusMonths(months + 1).isAfter(end)) {
            months++;
        }
        return Math.toIntExact(months);
    }

    /**
     * Whole years from {@code start} to {@code end}, counted the way Joda's {@code Years.yearsBetween} counted them: see
     * {@link #monthsBetween(LocalDate, LocalDate)}.
     */
    public static int yearsBetween(final LocalDate start, final LocalDate end) {
        return monthsBetween(start, end) / 12;
    }

    /**
     * The wall-clock time a {@code java.util.Date} date-time column holds, read in the server's zone: the same time
     * Joda's {@code new LocalDateTime(date)} gave. Handles the {@code java.sql.Timestamp} values JPA loads.
     */
    public static LocalDateTime toJavaLocalDateTime(final Date date) {
        return date == null ? null : LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(date.getTime()), ZoneId.systemDefault());
    }

    /**
     * The {@code java.util.Date} that stores the given wall-clock time in the server's zone: the same instant Joda's
     * {@code LocalDateTime.toDate()} gave.
     */
    public static Date toDate(final LocalDateTime dateTime) {
        return dateTime == null ? null : Date.from(dateTime.atZone(ZoneId.systemDefault()).toInstant());
    }

    /**
     * Parses a date-time the user typed, with the user's pattern ({@code dateFormat} or {@code dateTimeFormat}) and
     * locale, read as Joda-Time read it: see {@link UserDatePattern}. Throws {@link IllegalArgumentException} for text
     * that does not match.
     */
    public static LocalDateTime parseJavaLocalDateTime(final String text, final String pattern, final Locale locale) {
        return UserDatePattern.of(pattern).parseLocalDateTime(text, locale);
    }

    /** Formats a date with the user's pattern and locale, for echoing a date back in a message: see {@link UserDatePattern}. */
    public static String formatJavaLocalDate(final LocalDate date, final String pattern, final Locale locale) {
        return UserDatePattern.of(pattern).format(date, locale);
    }

    /**
     * Parses a date with the user's pattern and locale: see {@link UserDatePattern}. Throws
     * {@link IllegalArgumentException} for text that does not match.
     */
    public static LocalDate parseJavaLocalDate(final String text, final String pattern, final Locale locale) {
        return UserDatePattern.of(pattern).parseLocalDate(text, locale);
    }

    /**
     * Parses an ISO date with an optional time and no offset, as Joda's {@code LocalDateTime.parse(String)} did: see
     * {@link UserDatePattern#parseIsoLocalDateTime(String)}.
     */
    public static LocalDateTime parseJavaIsoLocalDateTime(final String text) {
        return UserDatePattern.parseIsoLocalDateTime(text);
    }

    public static String formatToSqlDate(final Date date) {
        final DateFormat df = new SimpleDateFormat("yyyy-MM-dd");
        df.setTimeZone(getTimeZoneOfTenant());
        final String formattedSqlDate = df.format(date);
        return formattedSqlDate;
    }

    public static boolean isDateInTheFuture(final LocalDate localDate) {
        return localDate.isAfter(getJavaLocalDateOfTenant());
    }
}
