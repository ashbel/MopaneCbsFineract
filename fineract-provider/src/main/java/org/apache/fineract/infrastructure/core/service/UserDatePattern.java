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

import java.text.DateFormatSymbols;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.MonthDay;
import java.time.Year;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A date pattern a client sends with a request ({@code dateFormat}, {@code dateTimeFormat}, {@code timeFormat}), read
 * and written with the meaning Joda-Time's {@code DateTimeFormat.forPattern} gave it, which clients rely on and which
 * {@link java.time.format.DateTimeFormatter} does not share. In particular:
 * <ul>
 * <li>{@code dd}, {@code MM}, {@code HH} and the like read one or two digits; {@code yyyy} reads up to nine digits and a
 * sign, unless another number follows it directly;</li>
 * <li>{@code yy} reads two digits around a pivot thirty years back, and a whole year when more digits are typed (unless
 * another number follows);</li>
 * <li>month, weekday and AM/PM names come from {@link DateFormatSymbols}, full or short, as written, in lower case or in
 * upper case; literal text matches in any case;</li>
 * <li>a pattern with a month or day but no year reads into the year 2000; fields are applied from the largest to the
 * smallest and checked against the calendar, then applied again, as Joda did;</li>
 * <li>the whole text must be read.</li>
 * </ul>
 * Text that does not match, and patterns Joda refused, throw {@link IllegalArgumentException}, as Joda did. Century,
 * week-year, week and time zone letters ({@code C x w z Z}), which no client of this platform sends, are refused too.
 */
public final class UserDatePattern {

    // the years Joda's ISO chronology took: one more for the year than for the year of era
    private static final int MIN_YEAR = -292275054;
    private static final int MAX_YEAR = 292278994;
    private static final int MAX_YEAR_OF_ERA = 292278993;

    /**
     * Patterns and locales come from requests, so the caches keep the most recently used entries only: a client sending
     * many distinct patterns or locales cannot grow them, and the patterns in use stay cached.
     */
    private static final int MAX_CACHED = 512;

    private static final Map<String, UserDatePattern> CACHE = lruCache();

    /** One element of a pattern: a literal, a number or a name. */
    private static final class Element {

        final Kind kind;
        final String literal;
        final int minPrinted;
        final int maxParsed;
        final boolean signed;
        final boolean full; // names: full names when printing
        final boolean lenientTwoDigitYear;

        Element(final Kind kind, final String literal, final int minPrinted, final int maxParsed, final boolean signed,
                final boolean full, final boolean lenientTwoDigitYear) {
            this.kind = kind;
            this.literal = literal;
            this.minPrinted = minPrinted;
            this.maxParsed = maxParsed;
            this.signed = signed;
            this.full = full;
            this.lenientTwoDigitYear = lenientTwoDigitYear;
        }
    }

    /**
     * The fields, in the order Joda applies them when it parses: by the span the field ranges over, largest first, then
     * by the field's own unit, largest first.
     */
    private enum Field {
        ERA, YEAR, YEAR_OF_ERA, MONTH, DAY_OF_YEAR, DAY_OF_MONTH, DAY_OF_WEEK, HALFDAY, HOUR_OF_DAY, CLOCKHOUR_OF_DAY, HOUR_OF_HALFDAY,
        CLOCKHOUR_OF_HALFDAY, MINUTE, SECOND, MILLIS
    }

    private enum Kind {
        LITERAL, TWO_DIGIT_YEAR, NUMBER, FRACTION, ERA_TEXT, MONTH_TEXT, WEEKDAY_TEXT, HALFDAY_TEXT
    }

    private final String pattern;
    private final List<Element> elements;
    private final List<Field> fields; // the field of each element, null for literals

    private UserDatePattern(final String pattern, final List<Element> elements, final List<Field> fields) {
        this.pattern = pattern;
        this.elements = elements;
        this.fields = fields;
    }

    /**
     * The pattern, read as Joda read it. Throws {@link IllegalArgumentException} for a pattern Joda refused (null, empty
     * or with a letter Joda did not know) or that uses a letter this class leaves out.
     */
    public static UserDatePattern of(final String pattern) {
        if (pattern == null || pattern.isEmpty()) { throw new IllegalArgumentException("Invalid pattern specification"); }
        return cached(CACHE, pattern, UserDatePattern::compile);
    }

    public LocalDate parseLocalDate(final String text, final Locale locale) {
        return parseLocalDateTime(text, locale).toLocalDate();
    }

    public MonthDay parseMonthDay(final String text, final Locale locale) {
        final LocalDateTime dateTime = parseLocalDateTime(text, locale);
        return MonthDay.of(dateTime.getMonthValue(), dateTime.getDayOfMonth());
    }

    /** Reads the text as Joda's {@code LocalDateTime.parse(text, DateTimeFormat.forPattern(pattern).withLocale(locale))}. */
    public LocalDateTime parseLocalDateTime(final String text, final Locale locale) {
        final Locale loc = locale == null ? Locale.getDefault() : locale;
        final List<Field> savedFields = new ArrayList<>();
        final List<Integer> savedValues = new ArrayList<>();
        int position = 0;
        for (int i = 0; i < this.elements.size(); i++) {
            final Element element = this.elements.get(i);
            final Field field = this.fields.get(i);
            final int end = parseElement(element, field, text, position, loc, savedFields, savedValues);
            if (end < 0) { throw new IllegalArgumentException(errorMessage(text, ~end)); }
            position = end;
        }
        if (position < text.length()) { throw new IllegalArgumentException(errorMessage(text, position)); }
        try {
            return resolve(savedFields, savedValues);
        } catch (final DateTimeException | ArithmeticException e) {
            final IllegalArgumentException failure = new IllegalArgumentException("Cannot parse \"" + text + "\": " + e.getMessage());
            failure.initCause(e);
            throw failure;
        }
    }

    /** Writes the date as Joda's {@code LocalDate.toString(pattern)}: time fields come out as {@code \ufffd}. */
    public String format(final LocalDate date, final Locale locale) {
        return format(date.atStartOfDay(), locale, true);
    }

    /** Writes the date-time as Joda's {@code toString(DateTimeFormat.forPattern(pattern).withLocale(locale))}. */
    public String format(final LocalDateTime dateTime, final Locale locale) {
        return format(dateTime, locale, false);
    }

    private String format(final LocalDateTime dateTime, final Locale locale, final boolean dateOnly) {
        final Locale loc = locale == null ? Locale.getDefault() : locale;
        final StringBuilder out = new StringBuilder();
        for (int i = 0; i < this.elements.size(); i++) {
            final Element element = this.elements.get(i);
            final Field field = this.fields.get(i);
            switch (element.kind) {
                case LITERAL:
                    out.append(element.literal);
                break;
                case TWO_DIGIT_YEAR:
                    int year = dateTime.getYear();
                    if (year < 0) {
                        year = -year;
                    }
                    appendPadded(out, year % 100, 2);
                break;
                case NUMBER:
                    if (dateOnly && isTimeField(field)) {
                        appendUnknown(out, element.minPrinted);
                    } else {
                        appendPadded(out, valueOf(field, dateTime), element.minPrinted);
                    }
                break;
                case FRACTION:
                    if (dateTime.getNano() / 1_000_000 == 0) {
                        // Joda wrote a zero fraction as all of the pattern's zeros
                        appendPadded(out, 0, element.minPrinted);
                        break;
                    }
                    // Joda keeps as many digits as a long holds for a second's milliseconds: at most 15
                    final int digits = Math.min(element.minPrinted, 15);
                    final long scaled = (long) (dateTime.getNano() / 1_000_000) * pow10(digits) / 1000;
                    appendPadded(out, scaled, digits);
                break;
                case ERA_TEXT:
                    out.append(Symbols.of(loc).eras[dateTime.getYear() <= 0 ? 0 : 1]);
                break;
                case MONTH_TEXT:
                    out.append(Symbols.of(loc).monthName(dateTime.getMonthValue(), element.full));
                break;
                case WEEKDAY_TEXT:
                    out.append(Symbols.of(loc).weekdayName(dateTime.getDayOfWeek().getValue(), element.full));
                break;
                case HALFDAY_TEXT:
                    if (dateOnly) {
                        appendUnknown(out, 1);
                    } else {
                        out.append(Symbols.of(loc).halfdayName(dateTime.getHour() / 12));
                    }
                break;
            }
        }
        return out.toString();
    }

    @Override
    public String toString() {
        return this.pattern;
    }

    /** A cache of at most {@link #MAX_CACHED} entries that drops the least recently used. */
    private static <K, V> Map<K, V> lruCache() {
        return Collections.synchronizedMap(new java.util.LinkedHashMap<K, V>(64, 0.75f, true) {

            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(final Map.Entry<K, V> eldest) {
                return size() > MAX_CACHED;
            }
        });
    }

    private static <K, V> V cached(final Map<K, V> cache, final K key, final java.util.function.Function<K, V> compute) {
        final V cached = cache.get(key);
        if (cached != null) { return cached; }
        // computed outside the lock: two threads may both compute a new key, and either result is right
        final V value = compute.apply(key);
        final V raced = cache.putIfAbsent(key, value);
        return raced != null ? raced : value;
    }

    // ---- pattern ----

    private static UserDatePattern compile(final String pattern) {
        final List<String> tokens = new ArrayList<>();
        final int[] index = { 0 };
        while (index[0] < pattern.length()) {
            tokens.add(parseToken(pattern, index));
            index[0]++;
        }
        final List<Element> elements = new ArrayList<>();
        final List<Field> fields = new ArrayList<>();
        for (int t = 0; t < tokens.size(); t++) {
            final String token = tokens.get(t);
            final int len = token.length();
            final boolean nextIsNumeric = t + 1 < tokens.size() && isNumericToken(tokens.get(t + 1));
            final char c = token.charAt(0);
            Field field = null;
            Element element;
            switch (c) {
                case '\'':
                    final String sub = token.substring(1);
                    if (sub.isEmpty()) {
                        continue;
                    }
                    element = new Element(Kind.LITERAL, sub, 0, 0, false, false, false);
                break;
                case 'y':
                case 'Y':
                    field = c == 'y' ? Field.YEAR : Field.YEAR_OF_ERA;
                    if (len == 2) {
                        field = Field.YEAR;
                        element = new Element(Kind.TWO_DIGIT_YEAR, null, 2, 2, false, false, !nextIsNumeric);
                    } else {
                        element = new Element(Kind.NUMBER, null, len, nextIsNumeric ? len : Math.max(9, len), c == 'y', false, false);
                    }
                break;
                case 'M':
                    field = Field.MONTH;
                    element = len >= 3 ? new Element(Kind.MONTH_TEXT, null, 0, 0, false, len >= 4, false)
                            : new Element(Kind.NUMBER, null, len, Math.max(2, len), false, false, false);
                break;
                case 'd':
                    field = Field.DAY_OF_MONTH;
                    element = number(len, 2);
                break;
                case 'D':
                    field = Field.DAY_OF_YEAR;
                    element = number(len, 3);
                break;
                case 'e':
                    field = Field.DAY_OF_WEEK;
                    element = number(len, 1);
                break;
                case 'E':
                    field = Field.DAY_OF_WEEK;
                    element = new Element(Kind.WEEKDAY_TEXT, null, 0, 0, false, len >= 4, false);
                break;
                case 'a':
                    field = Field.HALFDAY;
                    element = new Element(Kind.HALFDAY_TEXT, null, 0, 0, false, false, false);
                break;
                case 'h':
                    field = Field.CLOCKHOUR_OF_HALFDAY;
                    element = number(len, 2);
                break;
                case 'H':
                    field = Field.HOUR_OF_DAY;
                    element = number(len, 2);
                break;
                case 'k':
                    field = Field.CLOCKHOUR_OF_DAY;
                    element = number(len, 2);
                break;
                case 'K':
                    field = Field.HOUR_OF_HALFDAY;
                    element = number(len, 2);
                break;
                case 'm':
                    field = Field.MINUTE;
                    element = number(len, 2);
                break;
                case 's':
                    field = Field.SECOND;
                    element = number(len, 2);
                break;
                case 'S':
                    field = Field.MILLIS;
                    element = new Element(Kind.FRACTION, null, len, len, false, false, false);
                break;
                case 'G':
                    field = Field.ERA;
                    element = new Element(Kind.ERA_TEXT, null, 0, 0, false, false, false);
                break;
                case 'C':
                case 'x':
                case 'w':
                case 'z':
                case 'Z':
                    throw new IllegalArgumentException("Pattern component not supported: " + token);
                default:
                    throw new IllegalArgumentException("Illegal pattern component: " + token);
            }
            elements.add(element);
            fields.add(field);
        }
        return new UserDatePattern(pattern, Collections.unmodifiableList(elements), Collections.unmodifiableList(fields));
    }

    /** Joda's {@code appendDecimal}: more letters than the field's usual digits read that many digits. */
    private static Element number(final int minPrinted, final int maxParsed) {
        return new Element(Kind.NUMBER, null, minPrinted, Math.max(maxParsed, minPrinted), false, false, false);
    }

    /** Joda's {@code DateTimeFormat.parseToken}: a run of one letter, or literal text with quotes resolved. */
    private static String parseToken(final String pattern, final int[] indexRef) {
        final StringBuilder buf = new StringBuilder();
        int i = indexRef[0];
        final int length = pattern.length();
        char c = pattern.charAt(i);
        if (isLetter(c)) {
            buf.append(c);
            while (i + 1 < length && pattern.charAt(i + 1) == c) {
                buf.append(c);
                i++;
            }
        } else {
            buf.append('\'');
            boolean inLiteral = false;
            for (; i < length; i++) {
                c = pattern.charAt(i);
                if (c == '\'') {
                    if (i + 1 < length && pattern.charAt(i + 1) == '\'') {
                        i++;
                        buf.append(c);
                    } else {
                        inLiteral = !inLiteral;
                    }
                } else if (!inLiteral && isLetter(c)) {
                    i--;
                    break;
                } else {
                    buf.append(c);
                }
            }
        }
        indexRef[0] = i;
        return buf.toString();
    }

    private static boolean isLetter(final char c) {
        return c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z';
    }

    /** Joda's {@code DateTimeFormat.isNumericToken}. */
    private static boolean isNumericToken(final String token) {
        final char c = token.charAt(0);
        switch (c) {
            case 'c':
            case 'C':
            case 'x':
            case 'y':
            case 'Y':
            case 'd':
            case 'h':
            case 'H':
            case 'm':
            case 's':
            case 'S':
            case 'e':
            case 'D':
            case 'F':
            case 'W':
            case 'k':
            case 'K':
                return true;
            case 'M':
                return token.length() <= 2;
            default:
                return false;
        }
    }

    // ---- parsing ----

    /** The position after the element, or the complement of the position where it failed. */
    private static int parseElement(final Element element, final Field field, final String text, final int position, final Locale locale,
            final List<Field> savedFields, final List<Integer> savedValues) {
        switch (element.kind) {
            case LITERAL:
                return startsWithIgnoreCase(text, position, element.literal) ? position + element.literal.length() : ~position;
            case TWO_DIGIT_YEAR:
                return parseTwoDigitYear(element, text, position, savedFields, savedValues);
            case NUMBER:
                return parseNumber(element, field, text, position, savedFields, savedValues);
            case FRACTION:
                return parseFraction(element, text, position, savedFields, savedValues);
            case ERA_TEXT:
                return parseText(Symbols.of(locale).eraValues, Symbols.of(locale).eraMaxLength, field, text, position, savedFields,
                        savedValues);
            case MONTH_TEXT:
                return parseText(Symbols.of(locale).monthValues, Symbols.of(locale).monthMaxLength, field, text, position, savedFields,
                        savedValues);
            case WEEKDAY_TEXT:
                return parseText(Symbols.of(locale).weekdayValues, Symbols.of(locale).weekdayMaxLength, field, text, position,
                        savedFields, savedValues);
            case HALFDAY_TEXT:
                return parseText(Symbols.of(locale).halfdayValues, Symbols.of(locale).halfdayMaxLength, field, text, position,
                        savedFields, savedValues);
            default:
                throw new IllegalStateException(element.kind.name());
        }
    }

    private static boolean startsWithIgnoreCase(final String text, final int position, final String literal) {
        if (text.length() - position < literal.length()) { return false; }
        for (int i = 0; i < literal.length(); i++) {
            final char ch1 = text.charAt(position + i);
            final char ch2 = literal.charAt(i);
            if (ch1 != ch2) {
                final char u1 = Character.toUpperCase(ch1);
                final char u2 = Character.toUpperCase(ch2);
                if (u1 != u2 && Character.toLowerCase(u1) != Character.toLowerCase(u2)) { return false; }
            }
        }
        return true;
    }

    /** Joda's {@code NumberFormatter.parseInto}. */
    private static int parseNumber(final Element element, final Field field, final String text, final int start,
            final List<Field> savedFields, final List<Integer> savedValues) {
        int position = start;
        int limit = Math.min(element.maxParsed, text.length() - position);
        boolean positive = false;
        int length = 0;
        while (length < limit) {
            char c = text.charAt(position + length);
            if (length == 0 && (c == '-' || c == '+') && element.signed) {
                positive = c == '+';
                if (length + 1 >= limit || (c = text.charAt(position + length + 1)) < '0' || c > '9') {
                    break;
                }
                length++;
                limit = Math.min(limit + 1, text.length() - position);
                continue;
            }
            if (c < '0' || c > '9') {
                break;
            }
            length++;
        }
        if (length == 0) { return ~position; }
        final int value;
        if (length >= 9) {
            final String digits = positive ? text.substring(position + 1, position + length) : text.substring(position, position + length);
            try {
                value = Integer.parseInt(digits);
            } catch (final NumberFormatException e) {
                throw new IllegalArgumentException(e.getMessage(), e);
            }
            position += length;
        } else {
            int i = position;
            if (positive) {
                i++;
            }
            final boolean negative = text.charAt(i) == '-';
            if (negative) {
                i++;
            }
            final int end = position + length;
            int v = text.charAt(i++) - '0';
            while (i < end) {
                v = (v << 3) + (v << 1) + text.charAt(i++) - '0';
            }
            value = negative ? -v : v;
            position = end;
        }
        savedFields.add(field);
        savedValues.add(value);
        return position;
    }

    /** Joda's {@code TwoDigitYear.parseInto}, with the pivot thirty years back from the current year. */
    private static int parseTwoDigitYear(final Element element, final String text, final int start, final List<Field> savedFields,
            final List<Integer> savedValues) {
        int position = start;
        int limit = text.length() - position;
        if (!element.lenientTwoDigitYear) {
            limit = Math.min(2, limit);
            if (limit < 2) { return ~position; }
        } else {
            boolean hasSignChar = false;
            boolean negative = false;
            int length = 0;
            while (length < limit) {
                final char c = text.charAt(position + length);
                if (length == 0 && (c == '-' || c == '+')) {
                    hasSignChar = true;
                    negative = c == '-';
                    if (negative) {
                        length++;
                    } else {
                        // Skip the '+' for parseInt to succeed.
                        position++;
                        limit--;
                    }
                    continue;
                }
                if (c < '0' || c > '9') {
                    break;
                }
                length++;
            }
            if (length == 0) { return ~position; }
            if (hasSignChar || length != 2) {
                final int value;
                if (length >= 9) {
                    try {
                        value = Integer.parseInt(text.substring(position, position + length));
                    } catch (final NumberFormatException e) {
                        throw new IllegalArgumentException(e.getMessage(), e);
                    }
                } else {
                    int i = position;
                    if (negative) {
                        i++;
                    }
                    if (i >= text.length()) { return ~position; } // a sign alone
                    int v = text.charAt(i++) - '0';
                    while (i < position + length) {
                        v = (v << 3) + (v << 1) + text.charAt(i++) - '0';
                    }
                    value = negative ? -v : v;
                }
                savedFields.add(Field.YEAR);
                savedValues.add(value);
                return position + length;
            }
        }
        int year;
        char c = text.charAt(position);
        if (c < '0' || c > '9') { return ~position; }
        year = c - '0';
        c = text.charAt(position + 1);
        if (c < '0' || c > '9') { return ~position; }
        year = (year << 3) + (year << 1) + c - '0';
        final int pivot = Year.now().getValue() - 30;
        final int low = pivot - 50;
        final int t = low >= 0 ? low % 100 : 99 + (low + 1) % 100;
        year += low + (year < t ? 100 : 0) - t;
        savedFields.add(Field.YEAR);
        savedValues.add(year);
        return position + 2;
    }

    /** Joda's {@code Fraction.parseInto} for the fraction of a second, kept to the millisecond. */
    private static int parseFraction(final Element element, final String text, final int position, final List<Field> savedFields,
            final List<Integer> savedValues) {
        final int limit = Math.min(element.maxParsed, text.length() - position);
        long value = 0;
        long n = 1000L * 10; // the field's range in its unit, times ten
        int length = 0;
        while (length < limit) {
            final char c = text.charAt(position + length);
            if (c < '0' || c > '9') {
                break;
            }
            length++;
            final long nn = n / 10;
            value += (c - '0') * nn;
            n = nn;
        }
        value /= 10;
        if (length == 0) { return ~position; }
        if (value > Integer.MAX_VALUE) { return ~position; }
        savedFields.add(Field.MILLIS);
        savedValues.add((int) value);
        return position + length;
    }

    /** Joda's {@code TextField.parseInto}: the longest name, as written or wholly lower or upper case. */
    private static int parseText(final Map<String, Integer> values, final int maxLength, final Field field, final String text,
            final int position, final List<Field> savedFields, final List<Integer> savedValues) {
        final int limit = Math.min(text.length(), position + maxLength);
        for (int i = limit; i > position; i--) {
            final Integer value = values.get(text.substring(position, i));
            if (value != null) {
                savedFields.add(field);
                savedValues.add(value);
                return i;
            }
        }
        return ~position;
    }

    /**
     * Joda's {@code DateTimeParserBucket.computeMillis}: the fields in Joda's order, each from the start of its unit,
     * then all of them again; with no year and a month or day first, the year 2000.
     */
    private static LocalDateTime resolve(final List<Field> savedFields, final List<Integer> savedValues) {
        final Integer[] order = new Integer[savedFields.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Integer.compare(rank(savedFields.get(a)), rank(savedFields.get(b))));
        final List<Field> fields = new ArrayList<>();
        final List<Integer> values = new ArrayList<>();
        if (order.length > 0) {
            final Field first = savedFields.get(order[0]);
            if (first == Field.MONTH || first == Field.DAY_OF_YEAR || first == Field.DAY_OF_MONTH || first == Field.DAY_OF_WEEK) {
                fields.add(Field.YEAR);
                values.add(2000);
            }
        }
        for (final Integer i : order) {
            fields.add(savedFields.get(i));
            values.add(savedValues.get(i));
        }
        LocalDateTime value = LocalDateTime.of(1970, 1, 1, 0, 0);
        for (int i = 0; i < fields.size(); i++) {
            value = floor(set(value, fields.get(i), values.get(i)), fields.get(i));
        }
        for (int i = 0; i < fields.size(); i++) {
            value = set(value, fields.get(i), values.get(i));
            if (i == fields.size() - 1) {
                value = floor(value, fields.get(i));
            }
        }
        return value;
    }

    /** Joda's sort key; fields with the same span and unit keep the order they were read in. */
    private static int rank(final Field field) {
        switch (field) {
            case YEAR_OF_ERA:
                return Field.YEAR.ordinal();
            case CLOCKHOUR_OF_DAY:
                return Field.HOUR_OF_DAY.ordinal();
            case CLOCKHOUR_OF_HALFDAY:
                return Field.HOUR_OF_HALFDAY.ordinal();
            default:
                return field.ordinal();
        }
    }

    private static LocalDateTime set(final LocalDateTime value, final Field field, final int v) {
        switch (field) {
            case ERA:
                // Joda's GJEraDateTimeField: another era turns the year round, -year for year
                return (value.getYear() <= 0 ? 0 : 1) == v ? value : value.withYear(-value.getYear());
            case YEAR:
                if (v < MIN_YEAR || v > MAX_YEAR) { throw new DateTimeException("Value " + v + " for year is out of range"); }
                return value.with(ChronoField.YEAR, v);
            case YEAR_OF_ERA:
                if (v < 1 || v > MAX_YEAR_OF_ERA) { throw new DateTimeException("Value " + v + " for yearOfEra is out of range"); }
                return value.with(ChronoField.YEAR_OF_ERA, v);
            case MONTH:
                return value.with(ChronoField.MONTH_OF_YEAR, v);
            case DAY_OF_YEAR:
                return value.with(ChronoField.DAY_OF_YEAR, v);
            case DAY_OF_MONTH:
                return value.with(ChronoField.DAY_OF_MONTH, v);
            case DAY_OF_WEEK:
                return value.with(ChronoField.DAY_OF_WEEK, v);
            case HALFDAY:
                return value.with(ChronoField.AMPM_OF_DAY, v);
            case HOUR_OF_DAY:
                return value.with(ChronoField.HOUR_OF_DAY, v);
            case CLOCKHOUR_OF_DAY:
                return value.with(ChronoField.CLOCK_HOUR_OF_DAY, v);
            case HOUR_OF_HALFDAY:
                return value.with(ChronoField.HOUR_OF_AMPM, v);
            case CLOCKHOUR_OF_HALFDAY:
                return value.with(ChronoField.CLOCK_HOUR_OF_AMPM, v);
            case MINUTE:
                return value.with(ChronoField.MINUTE_OF_HOUR, v);
            case SECOND:
                return value.with(ChronoField.SECOND_OF_MINUTE, v);
            case MILLIS:
                return value.with(ChronoField.MILLI_OF_SECOND, v);
            default:
                throw new IllegalStateException(field.name());
        }
    }

    /** Joda's {@code roundFloor}: the start of the field's unit. */
    private static LocalDateTime floor(final LocalDateTime value, final Field field) {
        switch (field) {
            case ERA:
                // the start of the era: year 1, or for BC the earliest instant Joda had
                return value.getYear() > 0 ? LocalDateTime.of(1, 1, 1, 0, 0) : LocalDateTime.of(MIN_YEAR - 1, 1, 1, 0, 0);
            case YEAR:
            case YEAR_OF_ERA:
                return value.toLocalDate().withDayOfYear(1).atStartOfDay();
            case MONTH:
                return value.toLocalDate().withDayOfMonth(1).atStartOfDay();
            case DAY_OF_YEAR:
            case DAY_OF_MONTH:
            case DAY_OF_WEEK:
                return value.toLocalDate().atStartOfDay();
            case HALFDAY:
                return value.truncatedTo(ChronoUnit.DAYS).plusHours(value.getHour() / 12 * 12L);
            case HOUR_OF_DAY:
            case CLOCKHOUR_OF_DAY:
            case HOUR_OF_HALFDAY:
            case CLOCKHOUR_OF_HALFDAY:
                return value.truncatedTo(ChronoUnit.HOURS);
            case MINUTE:
                return value.truncatedTo(ChronoUnit.MINUTES);
            case SECOND:
                return value.truncatedTo(ChronoUnit.SECONDS);
            case MILLIS:
                return value.truncatedTo(ChronoUnit.MILLIS);
            default:
                throw new IllegalStateException(field.name());
        }
    }

    private static String errorMessage(final String text, final int position) {
        final int start = position + 32;
        final String sampleText = text.length() <= start + 3 ? text : text.substring(0, start).concat("...");
        if (position <= 0) { return "Invalid format: \"" + sampleText + '"'; }
        if (position >= text.length()) { return "Invalid format: \"" + sampleText + "\" is too short"; }
        return "Invalid format: \"" + sampleText + "\" is malformed at \"" + sampleText.substring(position) + '"';
    }

    // ---- printing ----

    private static int valueOf(final Field field, final LocalDateTime dateTime) {
        switch (field) {
            case YEAR:
                return dateTime.getYear();
            case YEAR_OF_ERA:
                return dateTime.get(ChronoField.YEAR_OF_ERA);
            case MONTH:
                return dateTime.getMonthValue();
            case DAY_OF_YEAR:
                return dateTime.getDayOfYear();
            case DAY_OF_MONTH:
                return dateTime.getDayOfMonth();
            case DAY_OF_WEEK:
                return dateTime.getDayOfWeek().getValue();
            case HOUR_OF_DAY:
                return dateTime.getHour();
            case CLOCKHOUR_OF_DAY:
                return dateTime.get(ChronoField.CLOCK_HOUR_OF_DAY);
            case HOUR_OF_HALFDAY:
                return dateTime.get(ChronoField.HOUR_OF_AMPM);
            case CLOCKHOUR_OF_HALFDAY:
                return dateTime.get(ChronoField.CLOCK_HOUR_OF_AMPM);
            case MINUTE:
                return dateTime.getMinute();
            case SECOND:
                return dateTime.getSecond();
            default:
                throw new IllegalStateException(field.name());
        }
    }

    private static boolean isTimeField(final Field field) {
        return field.ordinal() >= Field.HALFDAY.ordinal();
    }

    /** Joda's {@code appendUnknownString}: what it printed for a field the value does not have. */
    private static void appendUnknown(final StringBuilder out, final int length) {
        for (int i = 0; i < length; i++) {
            out.append('\ufffd');
        }
    }

    /** Joda's {@code FormatUtils.appendPaddedInteger}: a minus sign, then the digits padded with zeros. */
    private static void appendPadded(final StringBuilder out, final long value, final int size) {
        String digits = Long.toString(Math.abs(value));
        if (value < 0) {
            out.append('-');
        }
        for (int i = digits.length(); i < size; i++) {
            out.append('0');
        }
        out.append(digits);
    }

    private static long pow10(final int n) {
        long p = 1;
        for (int i = 0; i < n; i++) {
            p *= 10;
        }
        return p;
    }

    // ---- ISO ----

    /**
     * Reads an ISO date with an optional time and no offset as Joda's {@code LocalDateTime.parse(String)} did: a
     * calendar date ({@code yyyy}, {@code yyyy-MM} or {@code yyyy-MM-dd}), an ordinal date ({@code yyyy-DDD}) or a week
     * date ({@code xxxx-Www} or {@code xxxx-Www-e}), then optionally {@code T} and an hour, minutes and seconds, the
     * last of them with a decimal fraction after a point or a comma. Throws {@link IllegalArgumentException} for other
     * text.
     */
    public static LocalDateTime parseIsoLocalDateTime(final String text) {
        final IsoReader reader = new IsoReader(text);
        try {
            final LocalDateTime value = reader.read();
            if (value != null && reader.position == text.length()) { return value; }
        } catch (final DateTimeException | ArithmeticException e) {
            final IllegalArgumentException failure = new IllegalArgumentException("Cannot parse \"" + text + "\": " + e.getMessage());
            failure.initCause(e);
            throw failure;
        }
        throw new IllegalArgumentException(errorMessage(text, reader.failedAt()));
    }

    /** Joda's ISO {@code localDateOptionalTimeParser}, keeping the furthest a failed branch got for the message. */
    private static final class IsoReader {

        final String text;
        int position;
        int furthest;

        IsoReader(final String text) {
            this.text = text;
        }

        int failedAt() {
            return Math.max(this.furthest, this.position);
        }

        LocalDateTime read() {
            // the date: of the calendar, week and ordinal forms, the one that reads furthest, first on a tie; its fields
            // are checked only once it is chosen, as Joda checked them
            final int start = this.position;
            final int[][] fields = new int[3][];
            final int[] ends = { -1, -1, -1 };
            for (int form = 0; form < 3; form++) {
                this.position = start;
                fields[form] = form == 0 ? calendarDate() : form == 1 ? weekDate() : ordinalDate();
                ends[form] = fields[form] == null ? -1 : this.position;
            }
            int best = -1;
            for (int i = 0; i < 3; i++) {
                if (ends[i] >= 0 && (best < 0 || ends[i] > ends[best])) {
                    best = i;
                }
            }
            if (best < 0) {
                this.position = start;
                return null;
            }
            this.position = ends[best];
            final int beforeTime = this.position;
            long millisOfDay = 0;
            boolean timeRead = false;
            if (this.position < this.text.length() && Character.toUpperCase(this.text.charAt(this.position)) == 'T') {
                this.position++;
                millisOfDay = time();
                if (millisOfDay < 0) {
                    this.furthest = Math.max(this.furthest, this.position);
                    this.position = beforeTime;
                    millisOfDay = 0;
                } else {
                    timeRead = true;
                }
            }
            final LocalDate date = best == 0 ? toCalendarDate(fields[0]) : best == 1 ? toWeekDate(fields[1]) : toOrdinalDate(fields[2]);
            return timeRead ? date.atStartOfDay().plus(millisOfDay, ChronoUnit.MILLIS) : date.atStartOfDay();
        }

        private Integer year() {
            final int[] out = new int[1];
            final int end = signedNumber(9, out);
            if (end < 0) { return null; }
            this.position = end;
            return out[0];
        }

        private static void checkYear(final int year) {
            if (year < MIN_YEAR || year > MAX_YEAR) { throw new DateTimeException("Value " + year + " for year is out of range"); }
        }

        /** {year, month or -1, day or -1}, or null. */
        private int[] calendarDate() {
            final Integer year = year();
            if (year == null) { return null; }
            final int[] fields = { year, -1, -1 };
            final int afterYear = this.position;
            if (literal('-')) {
                final Integer month = unsignedNumber(2);
                if (month == null) {
                    this.position = afterYear;
                    return fields;
                }
                fields[1] = month;
                final int afterMonth = this.position;
                if (literal('-')) {
                    final Integer day = unsignedNumber(2);
                    if (day == null) {
                        this.position = afterMonth;
                        return fields;
                    }
                    fields[2] = day;
                }
            }
            return fields;
        }

        private static LocalDate toCalendarDate(final int[] fields) {
            checkYear(fields[0]);
            LocalDate date = LocalDate.of(fields[0], 1, 1);
            if (fields[1] != -1) {
                date = date.with(ChronoField.MONTH_OF_YEAR, fields[1]);
                if (fields[2] != -1) {
                    date = date.with(ChronoField.DAY_OF_MONTH, fields[2]);
                }
            }
            return date;
        }

        /** {year, day of year}, or null. */
        private int[] ordinalDate() {
            final Integer year = year();
            if (year == null) { return null; }
            if (!literal('-')) { return null; }
            final Integer dayOfYear = unsignedNumber(3);
            if (dayOfYear == null) { return null; }
            return new int[] { year, dayOfYear };
        }

        private static LocalDate toOrdinalDate(final int[] fields) {
            checkYear(fields[0]);
            return LocalDate.of(fields[0], 1, 1).with(ChronoField.DAY_OF_YEAR, fields[1]);
        }

        /** {week-based year, week, day of week or -1}, or null. */
        private int[] weekDate() {
            final Integer weekYear = year();
            if (weekYear == null) { return null; }
            if (!literal('-') || !literalIgnoreCase('W')) { return null; }
            final Integer week = unsignedNumber(2);
            if (week == null) { return null; }
            final int[] fields = { weekYear, week, -1 };
            final int afterWeek = this.position;
            if (literal('-')) {
                final Integer dayOfWeek = unsignedNumber(1);
                if (dayOfWeek == null) {
                    this.position = afterWeek;
                    return fields;
                }
                fields[2] = dayOfWeek;
            }
            return fields;
        }

        private static LocalDate toWeekDate(final int[] fields) {
            checkYear(fields[0]);
            LocalDate date = LocalDate.of(fields[0], 6, 1).with(IsoFields.WEEK_BASED_YEAR, fields[0]);
            date = date.with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, 1).with(ChronoField.DAY_OF_WEEK, 1);
            final long weeks = IsoFields.WEEK_OF_WEEK_BASED_YEAR.rangeRefinedBy(date).getMaximum();
            if (fields[1] < 1 || fields[1] > weeks) {
                throw new DateTimeException("Value " + fields[1] + " for weekOfWeekyear is out of range");
            }
            date = date.plusWeeks(fields[1] - 1L);
            if (fields[2] != -1) {
                date = date.with(ChronoField.DAY_OF_WEEK, fields[2]);
            }
            return date;
        }

        /** Milliseconds into the day, or -1 when no time element reads here. */
        private long time() {
            final Integer hour = unsignedNumber(2);
            if (hour == null) { return -1; }
            if (hour > 23) { throw new DateTimeException("Value " + hour + " for hourOfDay is out of range"); }
            long millis = hour * 3_600_000L;
            final int afterHour = this.position;
            if (literal(':')) {
                final Integer minute = unsignedNumber(2);
                if (minute != null) {
                    if (minute > 59) { throw new DateTimeException("Value " + minute + " for minuteOfHour is out of range"); }
                    millis += minute * 60_000L;
                    final int afterMinute = this.position;
                    if (literal(':')) {
                        final Integer second = unsignedNumber(2);
                        if (second != null) {
                            if (second > 59) {
                                throw new DateTimeException("Value " + second + " for secondOfMinute is out of range");
                            }
                            millis += second * 1000L;
                            final int afterSecond = this.position;
                            final long fraction = fraction(1000L);
                            if (fraction < 0) {
                                this.position = afterSecond;
                            } else {
                                millis += fraction;
                            }
                            return millis;
                        }
                    }
                    this.position = afterMinute;
                    final long fraction = fraction(60_000L);
                    if (fraction < 0) {
                        this.position = afterMinute;
                    } else {
                        millis += fraction;
                    }
                    return millis;
                }
            }
            this.position = afterHour;
            final long fraction = fraction(3_600_000L);
            if (fraction < 0) {
                this.position = afterHour;
            } else {
                millis += fraction;
            }
            return millis;
        }

        /** A '.' or ',' and one to nine digits, as milliseconds of a unit of the given length; -1 when absent. */
        private long fraction(final long unitMillis) {
            if (this.position >= this.text.length()) { return -1; }
            final char point = this.text.charAt(this.position);
            if (point != '.' && point != ',') { return -1; }
            final int start = this.position + 1;
            final int limit = Math.min(9, this.text.length() - start);
            long value = 0;
            long n = unitMillis * 10;
            int length = 0;
            while (length < limit) {
                final char c = this.text.charAt(start + length);
                if (c < '0' || c > '9') {
                    break;
                }
                length++;
                final long nn = n / 10;
                value += (c - '0') * nn;
                n = nn;
            }
            value /= 10;
            if (length == 0) {
                this.furthest = Math.max(this.furthest, start);
                return -1;
            }
            this.position = start + length;
            return value;
        }

        private boolean literal(final char c) {
            if (this.position < this.text.length() && this.text.charAt(this.position) == c) {
                this.position++;
                return true;
            }
            this.furthest = Math.max(this.furthest, this.position);
            return false;
        }

        private boolean literalIgnoreCase(final char c) {
            if (this.position < this.text.length() && startsWithIgnoreCase(this.text, this.position, String.valueOf(c))) {
                this.position++;
                return true;
            }
            this.furthest = Math.max(this.furthest, this.position);
            return false;
        }

        private Integer unsignedNumber(final int maxDigits) {
            final int limit = Math.min(maxDigits, this.text.length() - this.position);
            int length = 0;
            int value = 0;
            while (length < limit) {
                final char c = this.text.charAt(this.position + length);
                if (c < '0' || c > '9') {
                    break;
                }
                value = value * 10 + c - '0';
                length++;
            }
            if (length == 0) {
                this.furthest = Math.max(this.furthest, this.position);
                return null;
            }
            this.position += length;
            return value;
        }

        /** A signed number of up to {@code maxDigits} digits (Joda's {@code appendYear(4, 9)}); the end, or -1. */
        private int signedNumber(final int maxDigits, final int[] out) {
            final Element element = new Element(Kind.NUMBER, null, 4, maxDigits, true, false, false);
            final List<Field> fields = new ArrayList<>(1);
            final List<Integer> values = new ArrayList<>(1);
            final int end = parseNumber(element, Field.YEAR, this.text, this.position, fields, values);
            if (end < 0) {
                this.furthest = Math.max(this.furthest, this.position);
                return -1;
            }
            out[0] = values.get(0);
            return end;
        }
    }

    // ---- names ----

    /** The names Joda used: {@link DateFormatSymbols} for the locale, as written, in lower case and in upper case. */
    private static final class Symbols {

        private static final Map<Locale, Symbols> CACHE = lruCache();

        final String[] months = new String[13];
        final String[] shortMonths = new String[13];
        final String[] weekdays = new String[8]; // ISO numbering, Monday = 1
        final String[] shortWeekdays = new String[8];
        final String[] halfdays;
        final String[] eras;
        final Map<String, Integer> eraValues = new HashMap<>();
        final int eraMaxLength;
        final Map<String, Integer> monthValues = new HashMap<>();
        final Map<String, Integer> weekdayValues = new HashMap<>();
        final Map<String, Integer> halfdayValues = new HashMap<>();
        final int monthMaxLength;
        final int weekdayMaxLength;
        final int halfdayMaxLength;

        static Symbols of(final Locale locale) {
            return cached(CACHE, locale, Symbols::new);
        }

        private Symbols(final Locale locale) {
            final DateFormatSymbols dfs = DateFormatSymbols.getInstance(locale);
            final String[] m = dfs.getMonths();
            final String[] sm = dfs.getShortMonths();
            for (int i = 1; i <= 12; i++) {
                this.months[i] = m[i - 1];
                this.shortMonths[i] = sm[i - 1];
            }
            final String[] w = dfs.getWeekdays(); // Sunday = 1
            final String[] sw = dfs.getShortWeekdays();
            for (int i = 1; i <= 7; i++) {
                final int calendarDay = i == 7 ? 1 : i + 1;
                this.weekdays[i] = w[calendarDay];
                this.shortWeekdays[i] = sw[calendarDay];
            }
            this.halfdays = dfs.getAmPmStrings();
            this.eras = dfs.getEras();
            int maxEra = 0;
            for (int i = 0; i < 2; i++) {
                addNames(this.eraValues, this.eras[i], i, locale);
                maxEra = Math.max(maxEra, this.eras[i].length());
            }
            this.eraMaxLength = maxEra;
            int maxMonth = 0;
            for (int i = 1; i <= 12; i++) {
                addNames(this.monthValues, this.months[i], i, locale);
                maxMonth = Math.max(maxMonth, this.months[i].length());
            }
            for (int i = 1; i <= 12; i++) {
                addNames(this.monthValues, this.shortMonths[i], i, locale);
            }
            int maxWeekday = 0;
            for (int i = 1; i <= 7; i++) {
                addNames(this.weekdayValues, this.weekdays[i], i, locale);
                maxWeekday = Math.max(maxWeekday, this.weekdays[i].length());
            }
            for (int i = 1; i <= 7; i++) {
                addNames(this.weekdayValues, this.shortWeekdays[i], i, locale);
            }
            int maxHalfday = 0;
            for (int i = 0; i < 2; i++) {
                addNames(this.halfdayValues, this.halfdays[i], i, locale);
                maxHalfday = Math.max(maxHalfday, this.halfdays[i].length());
            }
            this.monthMaxLength = maxMonth;
            this.weekdayMaxLength = maxWeekday;
            this.halfdayMaxLength = maxHalfday;
        }

        /** Each spelling once; when two values share one, the later value wins, as in Joda's case-insensitive lookup. */
        private static void addNames(final Map<String, Integer> values, final String name, final int value, final Locale locale) {
            values.put(name, value);
            values.put(name.toLowerCase(locale), value);
            values.put(name.toUpperCase(locale), value);
        }

        String monthName(final int month, final boolean full) {
            return full ? this.months[month] : this.shortMonths[month];
        }

        String weekdayName(final int dayOfWeek, final boolean full) {
            return full ? this.weekdays[dayOfWeek] : this.shortWeekdays[dayOfWeek];
        }

        String halfdayName(final int halfday) {
            return this.halfdays[halfday];
        }
    }
}
