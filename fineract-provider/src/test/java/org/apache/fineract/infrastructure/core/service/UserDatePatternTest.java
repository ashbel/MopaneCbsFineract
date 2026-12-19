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
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.text.DateFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.MonthDay;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;

import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.junit.Test;

/**
 * {@link UserDatePattern} must read and write every pattern, locale and text exactly as Joda-Time's
 * {@code DateTimeFormat.forPattern(pattern).withLocale(locale)} did, and {@link UserDatePattern#parseIsoLocalDateTime}
 * as Joda's {@code LocalDateTime.parse(String)}. Each test compares the two on a fixed random sample and fails listing
 * the mismatches it found.
 */
public class UserDatePatternTest {

    private static final long SEED = 20261219L;
    private static final java.util.regex.Pattern BELOW_JODA_MIN_YEAR = java.util.regex.Pattern.compile("-0*29227505[5-9]");
    private static final int LISTED = 30;

    private static final String[] COMMON = { "dd MMMM yyyy", "dd MMM yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "MM/dd/yyyy", "dd-MM-yyyy",
            "d MMM yy", "dd-MM-yy", "ddMMyyyy", "yyyyMMdd", "dd MMMM", "MMMM dd", "dd MMMM yyyy HH:mm", "dd MMMM yyyy HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss.SSS", "HH:mm", "hh:mm a", "EEE, dd MMM yyyy", "EEEE dd MMMM yyyy", "D yyyy", "yyyy-'W'ww" };

    private static final String[] QUOTED = { "yyyy'T'HH:mm", "yyyy-MM-dd'T'HH:mm:ss.SSS", "dd 'de' MMMM 'de' yyyy", "''yy''",
            "dd''MM''yyyy", "'Day' D 'of' yyyy", "hh 'o''clock' a", "dd 'at' HH:mm", "'it''s' EEEE", "'unterminated dd", "yyyy'",
            "'yyyy'yyyy", "dd'.'MM'.'yyyy", "MMMM' 'dd", "yy'-'MM", "yy''MM", "yyyy''MM''dd", "''", "'T'HH", "dd'T'", "d'd'M'm'y" };

    /** Patterns no client writes, at the edges of what Joda accepted. */
    private static final String[] EXOTIC = { "SSSSSSSSSSSSSSSSSS", "ss.SSSSSSSSSSSSSSSS", "yyyyyyyyyy", "yyyyyyyyyyMM", "yyyyyyyyy",
            "dddd", "MMMMMM", "EEEEEE", "aaaa", "dd MMMM yyyy GG", "G yyyy", "YYYY G", "GGGG MM-dd", "Yyyyy", "yyyyY", "YYYY-MM-dd", "e", "ee", "DDDD", "HHH:mm" };

    private static final Locale[] LOCALES = { Locale.ENGLISH, Locale.UK, Locale.US, Locale.FRENCH, Locale.GERMAN, new Locale("es"),
            new Locale("pt", "BR"), new Locale("sw"), new Locale("ar"), null, Locale.getDefault() };

    // ---- the tests ----

    @Test
    public void patternsAreAcceptedAndRefusedAsJodaDid() {
        final Results results = new Results("of");
        final Random random = new Random(SEED);
        final List<String> patterns = new ArrayList<>(Arrays.asList(COMMON));
        patterns.addAll(Arrays.asList(QUOTED));
        final String letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
        for (int i = 0; i < 20_000; i++) {
            final StringBuilder p = new StringBuilder();
            final int n = 1 + random.nextInt(4);
            for (int j = 0; j < n; j++) {
                if (random.nextInt(3) == 0) {
                    p.append(pick(random, " ", "-", "'", "''", "'x'", ":", "/"));
                }
                final char c = letters.charAt(random.nextInt(letters.length()));
                final int run = 1 + random.nextInt(3);
                for (int k = 0; k < run; k++) {
                    p.append(c);
                }
            }
            patterns.add(p.toString());
        }
        patterns.add("");
        for (final String pattern : patterns) {
            final String mine = outcome(() -> UserDatePattern.of(pattern).toString());
            if (refused(pattern)) {
                continue;
            }
            final String joda = outcome(() -> {
                DateTimeFormat.forPattern(pattern);
                return pattern;
            });
            results.check(pattern, pattern, Locale.ROOT, "", joda, mine);
        }
        results.finish();
    }

    @Test
    public void cachesStayBoundedWhateverPatternsClientsSend() throws Exception {
        final UserDatePattern common = UserDatePattern.of("dd MMMM yyyy");
        for (int i = 0; i < 2_000; i++) {
            // a pattern in use stays cached however many others clients send
            assertTrue(common == UserDatePattern.of("dd MMMM yyyy"));
            final UserDatePattern pattern = UserDatePattern.of("dd-MM-yyyy 'n" + i + "'");
            assertEquals("05-01-2025 n" + i, pattern.format(LocalDate.of(2025, 1, 5), new Locale("x" + i)));
        }
        for (final Class<?> owner : new Class<?>[] { UserDatePattern.class,
                Class.forName(UserDatePattern.class.getName() + "$Symbols") }) {
            final java.lang.reflect.Field cache = owner.getDeclaredField("CACHE");
            cache.setAccessible(true);
            assertTrue(owner.getSimpleName(), ((Map<?, ?>) cache.get(null)).size() <= 512);
        }
        // and a new pattern is cached once the caches are full
        final UserDatePattern late = UserDatePattern.of("yyyy/MM/dd 'late'");
        assertTrue(late == UserDatePattern.of("yyyy/MM/dd 'late'"));
    }

    @Test
    public void parsingMatchesJoda() {
        final Results ldt = new Results("parseLocalDateTime");
        final Results ld = new Results("parseLocalDate");
        final Results md = new Results("parseMonthDay");
        final Random random = new Random(SEED + 1);
        for (final String pattern : parsePatterns(random)) {
            if (refused(pattern)) {
                continue;
            }
            final UserDatePattern mine = UserDatePattern.of(pattern);
            for (final Locale locale : LOCALES) {
                final DateTimeFormatter joda = DateTimeFormat.forPattern(pattern).withLocale(locale);
                final Set<String> texts = new LinkedHashSet<>();
                for (int i = 0; i < 12; i++) {
                    final LocalDateTime dateTime = randomDateTime(random);
                    final String printed = toJoda(dateTime).toString(joda);
                    texts.add(printed);
                    for (int m = 0; m < 6; m++) {
                        texts.add(mutate(printed, random, locale));
                    }
                }
                texts.add("");
                texts.addAll(yearVariants(pattern, joda));
                for (final String text : texts) {
                    compareParse(ldt, ld, md, pattern, mine, joda, locale, text);
                }
            }
        }
        // two-digit years around the pivot
        final int pivot = Year.now().getValue() - 30;
        for (final String pattern : new String[] { "dd-MM-yy", "d MMM yy", "yy-MM-dd", "yyMMdd", "ddMMyy", "yy", "MM/yy", "yyD" }) {
            final UserDatePattern mine = UserDatePattern.of(pattern);
            for (final Locale locale : new Locale[] { Locale.ENGLISH, null }) {
                final DateTimeFormatter joda = DateTimeFormat.forPattern(pattern).withLocale(locale);
                for (int year = pivot - 60; year <= pivot + 60; year++) {
                    final String printed = toJoda(LocalDateTime.of(year, 3, 1 + Math.floorMod(year, 28), 0, 0)).toString(joda);
                    compareParse(ldt, ld, md, pattern, mine, joda, locale, printed);
                    for (int m = 0; m < 4; m++) {
                        compareParse(ldt, ld, md, pattern, mine, joda, locale, mutate(printed, random, locale));
                    }
                }
                for (final String yy : new String[] { "-", "+", "-5", "+5", "+24", "-24", "5", "123", "0024", "-x", "+-", "--1", "1-",
                        "999999999", "1234567890", "-1234567890" }) {
                    final String printed = toJoda(LocalDateTime.of(2024, 3, 7, 0, 0)).toString(joda);
                    compareParse(ldt, ld, md, pattern, mine, joda, locale, printed.replace("24", yy));
                    compareParse(ldt, ld, md, pattern, mine, joda, locale, yy);
                }
            }
        }
        ldt.finishQuietly();
        ld.finishQuietly();
        md.finishQuietly();
        Results.failIfAny(ldt, ld, md);
    }

    @Test
    public void formattingMatchesJoda() {
        final Results ldtResults = new Results("format(LocalDateTime)");
        final Results ldResults = new Results("format(LocalDate)");
        final Random random = new Random(SEED + 2);
        for (final String pattern : parsePatterns(random)) {
            if (refused(pattern)) {
                continue;
            }
            final UserDatePattern mine = UserDatePattern.of(pattern);
            for (final Locale locale : LOCALES) {
                final DateTimeFormatter joda = DateTimeFormat.forPattern(pattern).withLocale(locale);
                for (int i = 0; i < 25; i++) {
                    final LocalDateTime dateTime = randomDateTime(random);
                    final String input = dateTime.toString();
                    ldtResults.check(pattern, pattern, locale, input, outcome(() -> quote(toJoda(dateTime).toString(joda))),
                            outcome(() -> quote(mine.format(dateTime, locale))));
                    final LocalDate date = dateTime.toLocalDate();
                    final org.joda.time.LocalDate jodaDate = new org.joda.time.LocalDate(date.getYear(), date.getMonthValue(),
                            date.getDayOfMonth());
                    ldResults.check(pattern, pattern, locale, date.toString(), outcome(() -> quote(jodaDate.toString(joda))),
                            outcome(() -> quote(mine.format(date, locale))));
                }
            }
        }
        ldtResults.finishQuietly();
        ldResults.finishQuietly();
        Results.failIfAny(ldtResults, ldResults);
    }

    @Test
    public void isoParsingMatchesJoda() {
        final Results results = new Results("parseIsoLocalDateTime");
        final Random random = new Random(SEED + 3);
        final List<String> base = new ArrayList<>(Arrays.asList("2024", "2024-02", "2024-02-29", "2023-02-29", "+2024-01-01",
                "-0001-12-31", "2024-060", "2024-366", "2023-366", "2024-W09", "2024-W09-4", "2024-w53", "2020-W53-7", "2024-02-29T10",
                "T10:15", "2024-02-29T10:15", "2024-02-29T10:15:30", "2024-02-29T10:15:30.123456789", "2024-02-29T10:15,5",
                "2024-02-29T10.25", "2024-02-29T10:15.5", "2024-02-29T24:00", "2024-02-29t10", "2024-02-29T", "2024-02-29T10:15Z",
                "2024-02-29T10:15+02:00", " 2024-02-29", "2024-02-29 ", "2024-02-29 10:15", "2024-w09-4", "2024-W9", "2024-W09-",
                "2024-2-9", "2024-02-9T1", "0", "-0", "+0", "", "T", "2024-", "2024--01", "2024-13", "2024-200", "2024-000", "2024-00",
                "2024-02-00", "2024-W00", "2024-W54", "2015-W53-7", "2026-W53", "2024-02-29T10:60", "2024-02-29T10:15:60",
                "2024-02-29T10:15:30.", "2024-02-29T10:15:30,", "2024-02-29T10:15:30.1234567891", "2024-02-29T10.", "2024-02-29T10:",
                "2024-02-29T10:15:", "123456789-01-01", "1234567890", "292278993-12-31", "292278994-01-01", "-292275054-01-01",
                "-292275055-01-01", "+1234567890", "+0000020240", "12000-06-15T23:59:59.999", "-50-01-01", "2024-1", "2024-60",
                "2024-366T10", "2024-W01-1T00", "2024-02-29T10:15:30.5Z", "2024-02-29T1:2:3", "2024-02-29T10:15:30.000000000001"));
        final List<String> samples = new ArrayList<>(base);
        for (int i = 0; i < 40_000; i++) {
            samples.add(randomIso(random));
        }
        final int size = samples.size();
        for (int i = 0; i < size; i++) {
            for (int m = 0; m < 4; m++) {
                samples.add(mutateIso(samples.get(i), random));
            }
        }
        for (final String text : samples) {
            results.check(isoShape(text), "ISO", Locale.ROOT, text, outcome(() -> render(org.joda.time.LocalDateTime.parse(text))),
                    outcome(() -> render(UserDatePattern.parseIsoLocalDateTime(text))));
        }
        results.finish();
    }

    // ---- comparisons ----

    private static void compareParse(final Results ldt, final Results ld, final Results md, final String pattern,
            final UserDatePattern mine, final DateTimeFormatter joda, final Locale locale, final String text) {
        ldt.check(pattern, pattern, locale, text, outcome(() -> render(org.joda.time.LocalDateTime.parse(text, joda))),
                outcome(() -> render(mine.parseLocalDateTime(text, locale))));
        ld.check(pattern, pattern, locale, text, outcome(() -> render(org.joda.time.LocalDate.parse(text, joda))),
                outcome(() -> render(mine.parseLocalDate(text, locale))));
        md.check(pattern, pattern, locale, text, outcome(() -> render(org.joda.time.MonthDay.parse(text, joda))),
                outcome(() -> render(mine.parseMonthDay(text, locale))));
    }

    /** The value, "IAE" for an {@link IllegalArgumentException}, or "!" and the class of any other throwable. */
    private static String outcome(final Callable<String> call) {
        try {
            return call.call();
        } catch (final IllegalArgumentException e) {
            return "IAE";
        } catch (final Throwable e) { // NOSONAR the comparison must see every kind of failure
            return "!" + e.getClass().getSimpleName();
        }
    }

    private static boolean refused(final String pattern) {
        try {
            UserDatePattern.of(pattern);
            return false;
        } catch (final IllegalArgumentException e) {
            return e.getMessage() != null && e.getMessage().startsWith("Pattern component not supported");
        }
    }

    private static String render(final org.joda.time.LocalDateTime v) {
        return dateTime(v.getYear(), v.getMonthOfYear(), v.getDayOfMonth(), v.getHourOfDay(), v.getMinuteOfHour(), v.getSecondOfMinute(),
                v.getMillisOfSecond() * 1_000_000L);
    }

    private static String render(final LocalDateTime v) {
        return dateTime(v.getYear(), v.getMonthValue(), v.getDayOfMonth(), v.getHour(), v.getMinute(), v.getSecond(), v.getNano());
    }

    private static String render(final org.joda.time.LocalDate v) {
        return v.getYear() + "-" + two(v.getMonthOfYear()) + "-" + two(v.getDayOfMonth());
    }

    private static String render(final LocalDate v) {
        return v.getYear() + "-" + two(v.getMonthValue()) + "-" + two(v.getDayOfMonth());
    }

    private static String render(final org.joda.time.MonthDay v) {
        return "--" + two(v.getMonthOfYear()) + "-" + two(v.getDayOfMonth());
    }

    private static String render(final MonthDay v) {
        return "--" + two(v.getMonthValue()) + "-" + two(v.getDayOfMonth());
    }

    private static String dateTime(final int y, final int mo, final int d, final int h, final int mi, final int s, final long nanos) {
        return y + "-" + two(mo) + "-" + two(d) + "T" + two(h) + ":" + two(mi) + ":" + two(s) + "." + String.format("%09d", nanos);
    }

    private static String two(final int v) {
        return v < 10 ? "0" + v : Integer.toString(v);
    }

    private static String quote(final String s) {
        return "\"" + s + "\"";
    }

    private static org.joda.time.LocalDateTime toJoda(final LocalDateTime v) {
        return new org.joda.time.LocalDateTime(v.getYear(), v.getMonthValue(), v.getDayOfMonth(), v.getHour(), v.getMinute(),
                v.getSecond(), v.getNano() / 1_000_000);
    }

    // ---- inputs ----

    private static List<String> parsePatterns(final Random random) {
        final List<String> patterns = new ArrayList<>(Arrays.asList(COMMON));
        patterns.addAll(Arrays.asList(QUOTED));
        patterns.addAll(Arrays.asList(EXOTIC));
        final Set<String> generated = new LinkedHashSet<>();
        while (generated.size() < 450) {
            generated.add(randomPattern(random, new int[] { 5, 4, 5, 3, 4, 2, 5, 2, 3, 3, 3, 3, 3, 3, 4, 3 }));
        }
        // and with no more letters than the field's digits, as clients write them
        while (generated.size() < 800) {
            generated.add(randomPattern(random, new int[] { 4, 4, 4, 2, 3, 1, 4, 1, 2, 2, 2, 2, 2, 2, 3, 2 }));
        }
        patterns.addAll(generated);
        return patterns;
    }

    private static String randomPattern(final Random random, final int[] maxRun) {
        final String letters = "yYMdDeEahHkKmsSG";
        final StringBuilder p = new StringBuilder();
        final int fields = 1 + random.nextInt(5);
        char previous = 0;
        for (int i = 0; i < fields; i++) {
            if (i > 0) {
                p.append(pick(random, "", "", "", "-", "/", " ", ":", ".", ",", ", ", "'T'", "'at'", "''", "'o''clock'", "_", " 'de' "));
            }
            int index = random.nextInt(letters.length());
            char c = letters.charAt(index);
            if (c == previous) {
                index = (index + 1) % letters.length();
                c = letters.charAt(index);
            }
            int run = 1 + random.nextInt(maxRun[index]);
            if (c == 'y' && random.nextBoolean()) {
                run = random.nextBoolean() ? 2 : 4;
            }
            for (int k = 0; k < run; k++) {
                p.append(c);
            }
            previous = c;
        }
        return p.toString();
    }

    private static LocalDateTime randomDateTime(final Random random) {
        final int year;
        switch (random.nextInt(4)) {
            case 0:
                year = -50 + random.nextInt(12_051);
            break;
            case 1:
                year = 1900 + random.nextInt(201);
            break;
            case 2:
                year = 1990 + random.nextInt(60);
            break;
            default:
                year = new int[] { 2000, 2024, 2023, 1900, 2100, 0, -1, 1, 9, 99, 100, 999, 9999, 10_000, 12_000, -50, 1996, 1946, 2045,
                        2046, 1945 }[random.nextInt(21)];
        }
        int month = 1 + random.nextInt(12);
        int day;
        if (random.nextInt(10) == 0 && Year.isLeap(year)) {
            month = 2;
            day = 29;
        } else {
            final int length = YearMonth.of(year, month).lengthOfMonth();
            day = random.nextInt(4) == 0 ? length : 1 + random.nextInt(length);
        }
        final int hour = random.nextInt(5) == 0 ? pick(random, 0, 11, 12, 23) : random.nextInt(24);
        final int millis = random.nextInt(3) == 0 ? 0 : random.nextInt(1000);
        return LocalDateTime.of(year, month, day, hour, random.nextInt(60), random.nextInt(60), millis * 1_000_000);
    }

    /** The text Joda printed for 7 March 2024 with its year replaced by long, signed and odd years. */
    private static List<String> yearVariants(final String pattern, final DateTimeFormatter joda) {
        final List<String> out = new ArrayList<>();
        if (!pattern.contains("yyy") && !pattern.contains("YYY")) {
            return out;
        }
        final String printed = toJoda(LocalDateTime.of(2024, 3, 7, 0, 0)).toString(joda);
        if (!printed.contains("2024")) {
            return out;
        }
        for (final String year : new String[] { "0", "00", "000", "0000", "-1", "-0001", "+2024", "+12345", "12345", "123456789",
                "1234567890", "292278993", "292278994", "-292275054", "-292275055", "999999999", "-999999999", "0000000002024",
                "+0000020240", "-", "+", "-0", "+-1", "100000", "-100000", "024", "24", "292278995", "-292275056", "-0000", "+0", "2147483647",
                "-2147483648", "2147483648" }) {
            out.add(printed.replaceFirst("2024", year));
        }
        return out;
    }

    private static String mutate(final String text, final Random random, final Locale locale) {
        if (text.isEmpty()) {
            return pick(random, "", "0", "x");
        }
        final int at = random.nextInt(text.length() + 1);
        switch (random.nextInt(16)) {
            case 0: { // drop a leading zero
                for (int i = 0; i + 1 < text.length(); i++) {
                    final int start = (at + i) % (text.length() - 1);
                    if (text.charAt(start) == '0' && Character.isDigit(text.charAt(start + 1))
                            && (start == 0 || !Character.isDigit(text.charAt(start - 1)))) {
                        return text.substring(0, start) + text.substring(start + 1);
                    }
                }
                return text.substring(1);
            }
            case 1: // drop a character
                return at < text.length() ? text.substring(0, at) + text.substring(at + 1) : text.substring(0, text.length() - 1);
            case 2: // an extra digit
                return text.substring(0, at) + random.nextInt(10) + text.substring(at);
            case 3: // a sign
                return text.substring(0, at) + pick(random, "-", "+") + text.substring(at);
            case 4: // a sign in front
                return pick(random, "-", "+") + text;
            case 5: { // a separator doubled or removed
                for (int i = 0; i < text.length(); i++) {
                    final int p = (at + i) % text.length();
                    final char c = text.charAt(p);
                    if (!Character.isLetterOrDigit(c)) {
                        return random.nextBoolean() ? text.substring(0, p) + c + text.substring(p)
                                : text.substring(0, p) + text.substring(p + 1);
                    }
                }
                return text + "-";
            }
            case 6: // trailing junk
                return text + pick(random, " ", "x", "0", "Z", ".", "00", "-1");
            case 7:
                return text.toLowerCase(Locale.ROOT);
            case 8:
                return text.toUpperCase(Locale.ROOT);
            case 9: { // mixed case
                final StringBuilder b = new StringBuilder(text);
                for (int i = 0; i < b.length(); i++) {
                    if (random.nextBoolean()) {
                        b.setCharAt(i, Character.isUpperCase(b.charAt(i)) ? Character.toLowerCase(b.charAt(i))
                                : Character.toUpperCase(b.charAt(i)));
                    }
                }
                return b.toString();
            }
            case 10:
            case 11:
                return swapName(text, random, locale);
            case 12: { // an invalid or edge value in place of a number
                final int[] run = digitRun(text, at);
                if (run == null) {
                    return text + "1";
                }
                return text.substring(0, run[0]) + pick(random, "31", "29", "30", "24", "13", "00", "0", "99", "60", "12", "366", "367", "8")
                        + text.substring(run[1]);
            }
            case 13: { // a long or negative number in place of one
                final int[] run = digitRun(text, at);
                if (run == null) {
                    return "1" + text;
                }
                return text.substring(0, run[0]) + pick(random, "123456789", "0002024", "-0001", "-1", "+1", "1234567890", "012", "0001")
                        + text.substring(run[1]);
            }
            case 14: // a character replaced
                return at < text.length() ? text.substring(0, at) + pick(random, "a", "1", " ", "-", ".", "\u00e9") + text.substring(at + 1)
                        : text;
            default: // truncated
                return text.substring(0, at);
        }
    }

    private static int[] digitRun(final String text, final int from) {
        for (int i = 0; i < text.length(); i++) {
            final int p = (from + i) % text.length();
            if (Character.isDigit(text.charAt(p)) && (p == 0 || !Character.isDigit(text.charAt(p - 1)))) {
                int end = p;
                while (end < text.length() && Character.isDigit(text.charAt(end))) {
                    end++;
                }
                return new int[] { p, end };
            }
        }
        return null;
    }

    /** A month, weekday or AM/PM name swapped for the other form, another locale's, or another case. */
    private static String swapName(final String text, final Random random, final Locale locale) {
        final DateFormatSymbols own = DateFormatSymbols.getInstance(locale == null ? Locale.getDefault() : locale);
        final DateFormatSymbols english = DateFormatSymbols.getInstance(Locale.ENGLISH);
        final List<String[]> pairs = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            pairs.add(new String[] { own.getMonths()[i], own.getShortMonths()[i], english.getMonths()[i], english.getShortMonths()[i] });
        }
        for (int i = 1; i <= 7; i++) {
            pairs.add(new String[] { own.getWeekdays()[i], own.getShortWeekdays()[i], english.getWeekdays()[i],
                    english.getShortWeekdays()[i] });
        }
        pairs.add(new String[] { own.getAmPmStrings()[0], own.getAmPmStrings()[1], "am", "pm" });
        String best = null;
        String[] bestPair = null;
        for (final String[] pair : pairs) {
            for (int k = 0; k < 2; k++) {
                if (!pair[k].isEmpty() && text.contains(pair[k]) && (best == null || pair[k].length() > best.length())) {
                    best = pair[k];
                    bestPair = pair;
                }
            }
        }
        if (best == null) {
            return text.toUpperCase(Locale.ROOT);
        }
        final String replacement;
        switch (random.nextInt(6)) {
            case 0:
                replacement = bestPair[0];
            break;
            case 1:
                replacement = bestPair[1];
            break;
            case 2:
                replacement = random.nextBoolean() ? bestPair[2] : bestPair[3];
            break;
            case 3:
                replacement = best.toLowerCase(locale == null ? Locale.getDefault() : locale);
            break;
            case 4:
                replacement = best.toUpperCase(locale == null ? Locale.getDefault() : locale);
            break;
            default:
                replacement = best.length() > 1 ? best.substring(0, best.length() - 1) : best + best;
        }
        return text.replaceFirst(java.util.regex.Pattern.quote(best), java.util.regex.Matcher.quoteReplacement(replacement));
    }

    private static String randomIso(final Random random) {
        final LocalDateTime v = randomDateTime(random);
        final StringBuilder b = new StringBuilder();
        final int year = v.getYear();
        final String yearText = year < 0 ? "-" + pad(-year, 4) : pad(year, 4);
        switch (random.nextInt(6)) {
            case 0:
                b.append(yearText);
            break;
            case 1:
                b.append(yearText).append('-').append(two(v.getMonthValue()));
            break;
            case 2:
            case 3:
                b.append(yearText).append('-').append(two(v.getMonthValue())).append('-').append(two(v.getDayOfMonth()));
            break;
            case 4:
                b.append(yearText).append('-').append(pad(v.getDayOfYear(), 3));
            break;
            default:
                final int weekYear = v.get(IsoFields.WEEK_BASED_YEAR);
                b.append(weekYear < 0 ? "-" + pad(-weekYear, 4) : pad(weekYear, 4)).append(random.nextInt(5) == 0 ? "-w" : "-W")
                        .append(two(v.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)));
                if (random.nextBoolean()) {
                    b.append('-').append(v.getDayOfWeek().getValue());
                }
        }
        if (random.nextInt(3) > 0) {
            b.append(random.nextInt(10) == 0 ? 't' : 'T').append(two(v.getHour()));
            final String point = random.nextInt(4) == 0 ? "," : ".";
            switch (random.nextInt(6)) {
                case 0:
                break;
                case 1:
                    b.append(point).append(digits(random, 1 + random.nextInt(9)));
                break;
                case 2:
                    b.append(':').append(two(v.getMinute()));
                break;
                case 3:
                    b.append(':').append(two(v.getMinute())).append(point).append(digits(random, 1 + random.nextInt(9)));
                break;
                case 4:
                    b.append(':').append(two(v.getMinute())).append(':').append(two(v.getSecond()));
                break;
                default:
                    b.append(':').append(two(v.getMinute())).append(':').append(two(v.getSecond())).append(point)
                            .append(digits(random, 1 + random.nextInt(9)));
            }
        }
        return b.toString();
    }

    private static String mutateIso(final String text, final Random random) {
        if (text.isEmpty()) {
            return "0";
        }
        final int at = random.nextInt(text.length() + 1);
        final String insert = pick(random, "0", "9", "-", "+", "T", "t", ":", ".", ",", "W", "w", " ", "Z", "+02:00", "5", "60", "24");
        switch (random.nextInt(5)) {
            case 0:
                return text.substring(0, at) + insert + text.substring(at);
            case 1:
                return at < text.length() ? text.substring(0, at) + text.substring(at + 1) : text.substring(1);
            case 2:
                return text.substring(0, at);
            case 3:
                return at < text.length() ? text.substring(0, at) + insert + text.substring(at + 1) : text + insert;
            default:
                return text + insert;
        }
    }

    /** The text with each run of digits replaced by its length, so that mismatches group by the form of the input. */
    private static String isoShape(final String text) {
        final java.util.regex.Matcher m = java.util.regex.Pattern.compile("[0-9]+").matcher(text);
        final StringBuilder b = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(b, "<" + m.group().length() + ">");
        }
        m.appendTail(b);
        return b.toString();
    }

    private static String digits(final Random random, final int n) {
        final StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) {
            b.append(random.nextInt(10));
        }
        return b.toString();
    }

    private static String pad(final int value, final int size) {
        final StringBuilder b = new StringBuilder(Integer.toString(value));
        while (b.length() < size) {
            b.insert(0, '0');
        }
        return b.toString();
    }

    @SafeVarargs
    private static <T> T pick(final Random random, final T... values) {
        return values[random.nextInt(values.length)];
    }

    private static String label(final Locale locale) {
        if (locale == null) {
            return "null";
        }
        return locale == Locale.ROOT ? "-" : locale.toString();
    }

    private static String escape(final String s) {
        final StringBuilder b = new StringBuilder();
        for (final char c : s.toCharArray()) {
            if (c < 0x20 || c > 0x7e) {
                b.append(String.format("\\u%04x", (int) c));
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    // ---- results ----

    /** Counts cases and keeps the mismatches by kind: the API, the pattern, and how each side ended. */
    private static final class Results {

        private final String api;
        private long cases;
        private long mismatches;
        private final List<String> listed = new ArrayList<>();
        private final Map<String, long[]> kinds = new LinkedHashMap<>();
        private final Map<String, String> examples = new LinkedHashMap<>();

        Results(final String api) {
            this.api = api;
        }

        void check(final String key, final String pattern, final Locale locale, final String input, final String joda, final String mine) {
            this.cases++;
            if (joda.equals(mine)) {
                return;
            }
            if (BELOW_JODA_MIN_YEAR.matcher(input).find() && mine.equals("IAE")) {
                // Joda overflowed on a year below its minimum and carried on with a wrong date; refusing it is right
                return;
            }
            if (eraWithoutYear(pattern) && belowJodaYears(pattern, locale, input)) {
                // a BC era with no year: Joda starts from its earliest instant and overflows into a wrong date
                return;
            }
            this.mismatches++;
            final String kind = key + " | joda " + shape(joda) + " / new " + shape(mine);
            final String line = this.api + " pattern=[" + escape(pattern) + "] locale=" + label(locale) + " input=[" + escape(input)
                    + "] joda=" + escape(joda) + " new=" + escape(mine);
            final long[] count = this.kinds.get(kind);
            if (count == null) {
                this.kinds.put(kind, new long[] { 1 });
                this.examples.put(kind, line);
                if (this.listed.size() < LISTED) {
                    this.listed.add(line);
                }
            } else {
                count[0]++;
            }
        }

        private static boolean eraWithoutYear(final String pattern) {
            final String letters = pattern.replaceAll("'[^']*'?", "");
            return letters.indexOf('G') >= 0 && letters.indexOf('y') < 0 && letters.indexOf('Y') < 0;
        }

        private static boolean belowJodaYears(final String pattern, final Locale locale, final String input) {
            try {
                return UserDatePattern.of(pattern).parseLocalDateTime(input, locale).getYear() < -292275054;
            } catch (final IllegalArgumentException e) {
                return false;
            }
        }

        private static String shape(final String outcome) {
            return outcome.equals("IAE") || outcome.startsWith("!") ? outcome : "value";
        }

        void finishQuietly() {
            System.out.println("== " + this.api + ": " + this.cases + " cases, " + this.mismatches + " mismatches in " + this.kinds.size()
                    + " kinds");
            this.kinds.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(3000)
                    .forEach(e -> System.out.println("   " + e.getValue()[0] + "x " + this.examples.get(e.getKey())));
        }

        void finish() {
            finishQuietly();
            failIfAny(this);
        }

        static void failIfAny(final Results... all) {
            final StringBuilder message = new StringBuilder();
            int listedCount = 0;
            for (final Results r : all) {
                if (r.mismatches == 0) {
                    continue;
                }
                message.append(r.api).append(": ").append(r.mismatches).append(" of ").append(r.cases).append(" cases differ from Joda\n");
                for (final String line : r.listed) {
                    if (listedCount++ < LISTED) {
                        message.append("  ").append(line).append('\n');
                    }
                }
            }
            if (message.length() > 0) {
                fail(message.toString());
            }
        }
    }
}
