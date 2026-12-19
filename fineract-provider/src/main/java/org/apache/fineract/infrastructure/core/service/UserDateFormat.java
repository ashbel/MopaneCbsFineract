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

import java.time.LocalDate;
import java.util.Locale;

import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;

/**
 * The date format a request asked for (its {@code dateFormat} and {@code locale}), for writing dates back into messages.
 * It formats as Joda did, through {@link DateUtils#formatJavaLocalDate(LocalDate, String, Locale)}; with no pattern it
 * gives ISO {@code yyyy-MM-dd}, as Joda's {@code toString(null)} did. A null locale is the server's default locale.
 */
public final class UserDateFormat {

    private static final UserDateFormat ISO = new UserDateFormat(null, null);

    private final String pattern;
    private final Locale locale;
    private final DateTimeFormatter jodaFormatter;

    private UserDateFormat(final String pattern, final Locale locale) {
        this(pattern, locale, null);
    }

    private UserDateFormat(final String pattern, final Locale locale, final DateTimeFormatter jodaFormatter) {
        this.pattern = pattern;
        this.locale = locale;
        this.jodaFormatter = jodaFormatter;
    }

    public static UserDateFormat of(final String pattern, final Locale locale) {
        return pattern == null ? ISO : new UserDateFormat(pattern, locale);
    }

    /**
     * A formatter that a module still on Joda-Time built; formats exactly as Joda's {@code toString(fmt)} did, ISO when
     * null.
     */
    public static UserDateFormat ofJoda(final DateTimeFormatter jodaFormatter) {
        return jodaFormatter == null ? ISO : new UserDateFormat(null, null, jodaFormatter);
    }

    /** ISO {@code yyyy-MM-dd}, for messages about dates the request did not send. */
    public static UserDateFormat iso() {
        return ISO;
    }

    public String format(final LocalDate date) {
        if (this.jodaFormatter != null) {
            return this.jodaFormatter.print(DateUtils.toJodaLocalDate(date));
        }
        return this.pattern == null ? date.toString() : DateUtils.formatJavaLocalDate(date, this.pattern, this.locale);
    }

    /** The same format for modules still on Joda-Time; null for ISO, which Joda's {@code toString} takes as ISO. */
    public DateTimeFormatter toJodaFormatter() {
        if (this.jodaFormatter != null) {
            return this.jodaFormatter;
        }
        return this.pattern == null ? null : DateTimeFormat.forPattern(this.pattern).withLocale(this.locale);
    }
}
