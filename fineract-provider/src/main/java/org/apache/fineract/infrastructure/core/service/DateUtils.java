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
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import org.apache.fineract.infrastructure.core.data.ApiParameterError;
import org.apache.fineract.infrastructure.core.domain.FineractPlatformTenant;
import org.apache.fineract.infrastructure.core.exception.PlatformApiDataValidationException;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.joda.time.LocalDateTime;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;

public class DateUtils {

    public static DateTimeZone getDateTimeZoneOfTenant() {
        final FineractPlatformTenant tenant = ThreadLocalContextUtil.getTenant();
        DateTimeZone zone = null;
        if (tenant != null) {
            zone = DateTimeZone.forID(tenant.getTimezoneId());
            TimeZone.getTimeZone(tenant.getTimezoneId());
        }
        return zone;
    }

    public static TimeZone getTimeZoneOfTenant() {
        final FineractPlatformTenant tenant = ThreadLocalContextUtil.getTenant();
        TimeZone zone = null;
        if (tenant != null) {
            zone = TimeZone.getTimeZone(tenant.getTimezoneId());
        }
        return zone;
    }

    public static Date getDateOfTenant() {
        return getLocalDateOfTenant().toDateTimeAtStartOfDay().toDate();
    }

    public static LocalDate getLocalDateOfTenant() {

        LocalDate today = new LocalDate();

        final DateTimeZone zone = getDateTimeZoneOfTenant();
        if (zone != null) {
            today = new LocalDate(zone);
        }

        return today;
    }

    /**
     * The tenant's today as a {@link java.time.LocalDate}. Code moved off Joda-Time uses this instead of
     * {@link #getLocalDateOfTenant()}.
     */
    public static java.time.LocalDate getJavaLocalDateOfTenant() {
        return toJavaLocalDate(getLocalDateOfTenant());
    }

    /**
     * Converts at a boundary between code still on Joda-Time and code moved to java.time. Remove once Joda is gone.
     */
    public static java.time.LocalDate toJavaLocalDate(final LocalDate date) {
        return date == null ? null : java.time.LocalDate.of(date.getYear(), date.getMonthOfYear(), date.getDayOfMonth());
    }

    /**
     * Converts at a boundary between code still on Joda-Time and code moved to java.time. Remove once Joda is gone.
     */
    public static java.time.LocalDateTime toJavaLocalDateTime(final LocalDateTime dateTime) {
        return dateTime == null ? null
                : java.time.LocalDateTime.of(dateTime.getYear(), dateTime.getMonthOfYear(), dateTime.getDayOfMonth(),
                        dateTime.getHourOfDay(), dateTime.getMinuteOfHour(), dateTime.getSecondOfMinute(),
                        dateTime.getMillisOfSecond() * 1_000_000);
    }

    /**
     * The tenant's current date and time as a {@link java.time.LocalDateTime}. Code moved off Joda-Time uses this
     * instead of {@link #getLocalDateTimeOfTenant()}.
     */
    public static java.time.LocalDateTime getJavaLocalDateTimeOfTenant() {
        final TimeZone zone = getTimeZoneOfTenant();
        return java.time.LocalDateTime.now(zone == null ? ZoneId.systemDefault() : zone.toZoneId());
    }

    /**
     * Converts at a boundary between code moved to java.time and code still on Joda-Time. Remove once Joda is gone.
     */
    public static LocalDate toJodaLocalDate(final java.time.LocalDate date) {
        return date == null ? null : new LocalDate(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }

    public static java.time.MonthDay toJavaMonthDay(final org.joda.time.MonthDay monthDay) {
        return monthDay == null ? null : java.time.MonthDay.of(monthDay.getMonthOfYear(), monthDay.getDayOfMonth());
    }

    public static org.joda.time.MonthDay toJodaMonthDay(final java.time.MonthDay monthDay) {
        return monthDay == null ? null : new org.joda.time.MonthDay(monthDay.getMonthValue(), monthDay.getDayOfMonth());
    }

    /**
     * The start of the given day in the server's zone, as entities with {@code java.util.Date} date columns store it:
     * the same instant Joda's {@code LocalDate.toDate()} gives.
     */
    public static Date toDateAtStartOfDay(final java.time.LocalDate date) {
        return date == null ? null : Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /**
     * {@link #toDateAtStartOfDay(java.time.LocalDate)} for a date handed over untyped, as the accounting bridge maps
     * do: loans and savings still put a Joda {@link LocalDate} there, share accounts a {@link java.time.LocalDate}.
     */
    public static Date bridgeDateAtStartOfDay(final Object date) {
        if (date == null) { return null; }
        if (date instanceof LocalDate) { return ((LocalDate) date).toDate(); }
        if (date instanceof java.time.LocalDate) { return toDateAtStartOfDay((java.time.LocalDate) date); }
        throw new IllegalArgumentException("Not a date: " + date.getClass().getName());
    }

    /**
     * The calendar day a {@code java.util.Date} date column holds, read in the server's zone: the same day Joda's
     * {@code LocalDate.fromDateFields} gives. Handles the {@code java.sql.Date} values JPA loads.
     */
    public static java.time.LocalDate toJavaLocalDate(final Date date) {
        if (date == null) { return null; }
        if (date instanceof java.sql.Date) { return ((java.sql.Date) date).toLocalDate(); }
        return java.time.LocalDate.ofInstant(date.toInstant(), ZoneId.systemDefault());
    }

    /**
     * {@link #toJavaLocalDate(Date)} for code that relied on Joda's {@code new LocalDate(date)} reading a null date as
     * today: a null date gives the tenant's today.
     */
    public static java.time.LocalDate toJavaLocalDateOrToday(final Date date) {
        return date == null ? getJavaLocalDateOfTenant() : toJavaLocalDate(date);
    }

    /**
     * Whole months from {@code start} to {@code end}, counted the way Joda's {@code Months.monthsBetween} counts them:
     * a month ends on the same day-of-month or, when the month is shorter, on its last day. So 31 January to
     * 29 February is one month here, where {@code ChronoUnit.MONTHS} says none. When {@code end} is before
     * {@code start} the count is the forward count from {@code end} to {@code start}, negated, as in Joda.
     */
    public static int monthsBetween(final java.time.LocalDate start, final java.time.LocalDate end) {
        if (end.isBefore(start)) { return -monthsBetween(end, start); }
        long months = java.time.temporal.ChronoUnit.MONTHS.between(start, end);
        while (!start.plusMonths(months + 1).isAfter(end)) {
            months++;
        }
        return Math.toIntExact(months);
    }

    /**
     * Whole years from {@code start} to {@code end}, counted the way Joda's {@code Years.yearsBetween} counts them: see
     * {@link #monthsBetween(java.time.LocalDate, java.time.LocalDate)}.
     */
    public static int yearsBetween(final java.time.LocalDate start, final java.time.LocalDate end) {
        return monthsBetween(start, end) / 12;
    }

    /**
     * The wall-clock time a {@code java.util.Date} date-time column holds, read in the server's zone: the same time
     * Joda's {@code new LocalDateTime(date)} gives. Handles the {@code java.sql.Timestamp} values JPA loads.
     */
    public static java.time.LocalDateTime toJavaLocalDateTime(final Date date) {
        return date == null ? null
                : java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(date.getTime()), ZoneId.systemDefault());
    }

    /**
     * The {@code java.util.Date} that stores the given wall-clock time in the server's zone: the same instant Joda's
     * {@code LocalDateTime.toDate()} gives.
     */
    public static Date toDate(final java.time.LocalDateTime dateTime) {
        return dateTime == null ? null : Date.from(dateTime.atZone(ZoneId.systemDefault()).toInstant());
    }

    /**
     * Parses a date-time the user typed, with the user's Joda-style pattern ({@code dateFormat} or
     * {@code dateTimeFormat}) and locale. Joda reads one-digit days and hours where the pattern has two, which
     * java.time does not, so the parsing stays with Joda until Joda is removed. Throws
     * {@link IllegalArgumentException} for text that does not match, as Joda did.
     */
    public static java.time.LocalDateTime parseJavaLocalDateTime(final String text, final String pattern, final Locale locale) {
        final LocalDateTime dateTime = LocalDateTime.parse(text, DateTimeFormat.forPattern(pattern).withLocale(locale));
        return toJavaLocalDateTime(dateTime);
    }

    /**
     * Formats a date with the user's Joda-style pattern and locale, for echoing a date back in a message: see
     * {@link #parseJavaLocalDateTime(String, String, Locale)}.
     */
    public static String formatJavaLocalDate(final java.time.LocalDate date, final String pattern, final Locale locale) {
        return toJodaLocalDate(date).toString(DateTimeFormat.forPattern(pattern).withLocale(locale));
    }

    /**
     * Parses a date with a Joda-style pattern and locale: see {@link #parseJavaLocalDateTime(String, String, Locale)}.
     * Throws {@link IllegalArgumentException} for text that does not match, as Joda did.
     */
    public static java.time.LocalDate parseJavaLocalDate(final String text, final String pattern, final Locale locale) {
        return toJavaLocalDate(LocalDate.parse(text, DateTimeFormat.forPattern(pattern).withLocale(locale)));
    }

    /**
     * Parses an ISO date with an optional time and no offset, as Joda's {@code LocalDateTime.parse(String)} does: it also
     * takes forms java.time does not, such as a date alone.
     */
    public static java.time.LocalDateTime parseJavaIsoLocalDateTime(final String text) {
        return toJavaLocalDateTime(LocalDateTime.parse(text));
    }

    public static LocalDateTime getLocalDateTimeOfTenant() {

        LocalDateTime today = new LocalDateTime();

        final DateTimeZone zone = getDateTimeZoneOfTenant();
        if (zone != null) {
            today = new LocalDateTime(zone);
        }

        return today;
    }

    public static LocalDate parseLocalDate(final String stringDate, final String pattern) {

        try {
            final DateTimeFormatter dateStringFormat = DateTimeFormat.forPattern(pattern);
            dateStringFormat.withZone(getDateTimeZoneOfTenant());
            final DateTime dateTime = dateStringFormat.parseDateTime(stringDate);
            return dateTime.toLocalDate();
        } catch (final IllegalArgumentException e) {
            final List<ApiParameterError> dataValidationErrors = new ArrayList<>();
            final ApiParameterError error = ApiParameterError.parameterError("validation.msg.invalid.date.pattern", "The parameter date ("
                    + stringDate + ") is invalid w.r.t. pattern " + pattern, "date", stringDate, pattern);
            dataValidationErrors.add(error);
            throw new PlatformApiDataValidationException("validation.msg.validation.errors.exist", "Validation errors exist.",
                    dataValidationErrors);
        }
    }

    public static String formatToSqlDate(final Date date) {
        final DateFormat df = new SimpleDateFormat("yyyy-MM-dd");
        df.setTimeZone(getTimeZoneOfTenant());
        final String formattedSqlDate = df.format(date);
        return formattedSqlDate;
    }

    public static boolean isDateInTheFuture(final LocalDate localDate) {
        return localDate.isAfter(getLocalDateOfTenant());
    }

    public static boolean isDateInTheFuture(final java.time.LocalDate localDate) {
        return localDate.isAfter(getJavaLocalDateOfTenant());
    }
}