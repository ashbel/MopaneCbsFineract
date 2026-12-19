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
package org.apache.fineract.portfolio.calendar.service;

import java.text.ParseException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.StringTokenizer;
import java.util.TimeZone;
import java.util.function.Function;
import net.fortuna.ical4j.model.Month;
import net.fortuna.ical4j.model.Recur;
import net.fortuna.ical4j.model.WeekDay;
import net.fortuna.ical4j.transform.recurrence.Frequency;

/**
 * An iCalendar recurrence rule ({@code RRULE} value) as the platform stores it for calendars and working days.
 * <p>
 * Rules are read as ical4j 1.0.4 read them, which is how every stored rule was written and checked: rule part names,
 * frequencies and day names in upper case only, unknown parts ignored, empty parts skipped, and the same
 * {@link IllegalArgumentException} messages for parts that are out of range. Only a malformed {@code UNTIL} date is a
 * {@link ParseException}.
 * <p>
 * Dates are generated as ical4j 1.0.4 generated them. A rule without {@code BY...} parts steps from the seed by the
 * frequency and interval, each step from the last one, so a monthly rule started on the 31st moves to the 28th after
 * February and stays there ({@link CalendarUtils#adjustDate} restores the day for display). Rules with {@code BY...} parts are
 * expanded by ical4j 4, within periods that end the day before the period end, as before.
 */
public final class RecurrenceRule {

    private static final List<String> FREQUENCIES = List.of("SECONDLY", "MINUTELY", "HOURLY", "DAILY", "WEEKLY", "MONTHLY", "YEARLY");
    private static final List<String> DAYS = List.of("SU", "MO", "TU", "WE", "TH", "FR", "SA");

    private final String frequency;
    private final int interval;
    private final int count;
    private final LocalDate until;
    private final List<Integer> secondList;
    private final List<Integer> minuteList;
    private final List<Integer> hourList;
    private final List<String> dayList;
    private final List<Integer> monthDayList;
    private final List<Integer> yearDayList;
    private final List<Integer> weekNoList;
    private final List<Integer> monthList;
    private final List<Integer> setPosList;
    private final String weekStartDay;

    private RecurrenceRule(final String frequency, final int interval, final int count, final LocalDate until,
            final List<Integer> secondList, final List<Integer> minuteList, final List<Integer> hourList, final List<String> dayList,
            final List<Integer> monthDayList, final List<Integer> yearDayList, final List<Integer> weekNoList,
            final List<Integer> monthList, final List<Integer> setPosList, final String weekStartDay) {
        this.frequency = frequency;
        this.interval = interval;
        this.count = count;
        this.until = until;
        this.secondList = secondList;
        this.minuteList = minuteList;
        this.hourList = hourList;
        this.dayList = dayList;
        this.monthDayList = monthDayList;
        this.yearDayList = yearDayList;
        this.weekNoList = weekNoList;
        this.monthList = monthList;
        this.setPosList = setPosList;
        this.weekStartDay = weekStartDay;
    }

    /**
     * Reads a rule such as {@code FREQ=WEEKLY;INTERVAL=2;BYDAY=MO}.
     *
     * @throws ParseException
     *             if the {@code UNTIL} date is not a date
     * @throws IllegalArgumentException
     *             if the rule has no valid frequency, or a part is missing its value or is out of range
     */
    public static RecurrenceRule parse(final String rule) throws ParseException {
        String frequency = null;
        int interval = -1;
        int count = -1;
        LocalDate until = null;
        List<Integer> secondList = List.of();
        List<Integer> minuteList = List.of();
        List<Integer> hourList = List.of();
        List<String> dayList = List.of();
        List<Integer> monthDayList = List.of();
        List<Integer> yearDayList = List.of();
        List<Integer> weekNoList = List.of();
        List<Integer> monthList = List.of();
        List<Integer> setPosList = List.of();
        String weekStartDay = null;

        final StringTokenizer tokens = new StringTokenizer(rule, ";=");
        while (tokens.hasMoreTokens()) {
            final String token = tokens.nextToken();
            switch (token) {
                case "FREQ" -> frequency = nextToken(tokens, token);
                case "UNTIL" -> until = parseUntil(nextToken(tokens, token));
                case "COUNT" -> count = Integer.parseInt(nextToken(tokens, token));
                case "INTERVAL" -> interval = Integer.parseInt(nextToken(tokens, token));
                case "BYSECOND" -> secondList = numbers(nextToken(tokens, token), 0, 59, false);
                case "BYMINUTE" -> minuteList = numbers(nextToken(tokens, token), 0, 59, false);
                case "BYHOUR" -> hourList = numbers(nextToken(tokens, token), 0, 23, false);
                case "BYDAY" -> dayList = weekDays(nextToken(tokens, token));
                case "BYMONTHDAY" -> monthDayList = numbers(nextToken(tokens, token), 1, 31, true);
                case "BYYEARDAY" -> yearDayList = numbers(nextToken(tokens, token), 1, 366, true);
                case "BYWEEKNO" -> weekNoList = numbers(nextToken(tokens, token), 1, 53, true);
                case "BYMONTH" -> monthList = numbers(nextToken(tokens, token), 1, 12, false);
                case "BYSETPOS" -> setPosList = numbers(nextToken(tokens, token), 1, 366, true);
                case "WKST" -> weekStartDay = nextToken(tokens, token);
                default -> nextToken(tokens, token); // an experimental part: kept by ical4j, never used
            }
        }
        if (frequency == null) {
            throw new IllegalArgumentException("A recurrence rule MUST contain a FREQ rule part.");
        }
        if (!FREQUENCIES.contains(frequency)) {
            throw new IllegalArgumentException("Invalid FREQ rule part '" + frequency + "' in recurrence rule");
        }
        return new RecurrenceRule(frequency, interval, count, until, secondList, minuteList, hourList, dayList, monthDayList,
                yearDayList, weekNoList, monthList, setPosList, weekStartDay);
    }

    private static String nextToken(final StringTokenizer tokens, final String lastToken) {
        if (!tokens.hasMoreTokens()) {
            throw new IllegalArgumentException("Missing expected token, last token: " + lastToken);
        }
        return tokens.nextToken();
    }

    private static List<Integer> numbers(final String value, final int min, final int max, final boolean negativeAllowed) {
        final List<Integer> numbers = new ArrayList<>();
        final StringTokenizer tokens = new StringTokenizer(value, ",");
        while (tokens.hasMoreTokens()) {
            final int number = parseInt(tokens.nextToken());
            int abs = number;
            if (number < 0) {
                if (!negativeAllowed) {
                    throw new IllegalArgumentException("Negative value not allowed: " + number);
                }
                abs = Math.abs(number);
            }
            if (abs < min || abs > max) {
                throw new IllegalArgumentException("Value not in range [" + min + ".." + max + "]: " + number);
            }
            numbers.add(number);
        }
        return Collections.unmodifiableList(numbers);
    }

    private static int parseInt(final String value) {
        return value.charAt(0) == '+' ? Integer.parseInt(value.substring(1)) : Integer.parseInt(value);
    }

    private static List<String> weekDays(final String value) {
        final List<String> days = new ArrayList<>();
        final StringTokenizer tokens = new StringTokenizer(value, ",");
        while (tokens.hasMoreTokens()) {
            final String day = tokens.nextToken();
            if (day.length() < 2) {
                // ical4j 1.0.4 failed here with StringIndexOutOfBoundsException; reject it as any other bad day
                throw new IllegalArgumentException("Invalid day: " + day);
            }
            if (day.length() > 2) {
                parseInt(day.substring(0, day.length() - 2));
            }
            if (!DAYS.contains(day.substring(day.length() - 2))) {
                throw new IllegalArgumentException("Invalid day: " + day.substring(day.length() - 2));
            }
            days.add(day);
        }
        return Collections.unmodifiableList(days);
    }

    /**
     * A date ({@code yyyyMMdd}) is that day; a date and time is its day in the server's zone, as a day's meetings are
     * compared with it.
     */
    private static LocalDate parseUntil(final String value) throws ParseException {
        if (value.indexOf('T') < 0) {
            return parseDay(value);
        }
        if (value.endsWith("Z")) {
            return parseDate(value, "yyyyMMdd'T'HHmmss'Z'", TimeZone.getTimeZone("UTC"), false);
        }
        return parseDate(value, "yyyyMMdd'T'HHmmss", TimeZone.getDefault(), true);
    }

    /**
     * A date as ical4j 1.0.4's own strict {@code yyyyMMdd} parser read it: exactly eight characters, each field read with
     * {@link Integer#parseInt}, and the date checked by a strict calendar.
     */
    private static LocalDate parseDay(final String value) throws ParseException {
        if (value.length() > 8) {
            throw new ParseException("Unparseable date: \"" + value + "\"", 8);
        }
        try {
            final GregorianCalendar calendar = new GregorianCalendar(TimeZone.getDefault());
            calendar.setLenient(false);
            calendar.set(Integer.parseInt(value.substring(0, 4)), Integer.parseInt(value.substring(4, 6)) - 1,
                    Integer.parseInt(value.substring(6, 8)), 0, 0, 0);
            calendar.set(java.util.Calendar.MILLISECOND, 0);
            return calendar.getTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        } catch (final RuntimeException e) {
            throw new ParseException("Unparseable date: \"" + value + "\"", 0);
        }
    }

    private static LocalDate parseDate(final String value, final String pattern, final TimeZone zone, final boolean lenient)
            throws ParseException {
        final SimpleDateFormat format = new SimpleDateFormat(pattern);
        format.setTimeZone(zone);
        format.setLenient(lenient);
        final ParsePosition position = new ParsePosition(0);
        final java.util.Date date = format.parse(value, position);
        if (date == null) {
            throw new ParseException("Unparseable date: \"" + value + "\"", position.getErrorIndex());
        }
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    public String getFrequency() {
        return this.frequency;
    }

    /** The interval, or -1 if the rule has none. */
    public int getInterval() {
        return this.interval;
    }

    /** The count, or -1 if the rule has none. */
    public int getCount() {
        return this.count;
    }

    /** The last possible date, or null. */
    public LocalDate getUntil() {
        return this.until;
    }

    /** The {@code BYDAY} values, such as {@code MO} or {@code -1FR}. */
    public List<String> getDayList() {
        return this.dayList;
    }

    public List<Integer> getMonthDayList() {
        return this.monthDayList;
    }

    public List<Integer> getSetPosList() {
        return this.setPosList;
    }

    /** This rule with another interval. */
    public RecurrenceRule withInterval(final int newInterval) {
        return new RecurrenceRule(this.frequency, newInterval, this.count, this.until, this.secondList, this.minuteList, this.hourList,
                this.dayList, this.monthDayList, this.yearDayList, this.weekNoList, this.monthList, this.setPosList, this.weekStartDay);
    }

    /** This rule with another frequency, such as {@code MONTHLY}. */
    public RecurrenceRule withFrequency(final String newFrequency) {
        if (newFrequency == null) {
            throw new IllegalArgumentException("A recurrence rule MUST contain a FREQ rule part.");
        }
        if (!FREQUENCIES.contains(newFrequency)) {
            throw new IllegalArgumentException("Invalid FREQ rule part '" + newFrequency + "' in recurrence rule");
        }
        return new RecurrenceRule(newFrequency, this.interval, this.count, this.until, this.secondList, this.minuteList, this.hourList,
                this.dayList, this.monthDayList, this.yearDayList, this.weekNoList, this.monthList, this.setPosList, this.weekStartDay);
    }

    private boolean isPlain() {
        return this.secondList.isEmpty() && this.minuteList.isEmpty() && this.hourList.isEmpty() && this.dayList.isEmpty()
                && this.monthDayList.isEmpty() && this.yearDayList.isEmpty() && this.weekNoList.isEmpty() && this.monthList.isEmpty()
                && this.setPosList.isEmpty();
    }

    private boolean hasCount() {
        return this.count >= 1;
    }

    /**
     * The first date after {@code startDate}, on or after the seed, or null if the rule ends first.
     */
    public LocalDate getNextDate(final LocalDate seed, final LocalDate startDate) {
        if (!isPlain()) {
            return toRecur().getNextDate(seed, startDate);
        }
        LocalDateTime step = seed.atStartOfDay();
        if (!hasCount()) {
            step = lastStepBefore(seed.atStartOfDay(), startDate.atStartOfDay());
        }
        int invalidCandidateCount = 0;
        LocalDate candidate = null;
        while (true) {
            if (this.until != null && candidate != null && candidate.isAfter(this.until)) {
                break;
            }
            if (this.count > 0 && invalidCandidateCount >= this.count) {
                break;
            }
            candidate = step.toLocalDate();
            if (!candidate.isBefore(seed)) {
                if (!candidate.isAfter(startDate)) {
                    invalidCandidateCount++;
                } else if (this.count > 0 && invalidCandidateCount >= this.count) {
                    break;
                } else if (!(this.until != null && candidate.isAfter(this.until))) {
                    return candidate;
                }
            }
            step = increment(step);
        }
        return null;
    }

    /**
     * The dates from {@code periodStart} up to the day before {@code periodEnd}, on or after the seed, sorted. With a
     * positive {@code maxCount}, dates are taken a period (a day, week, month... of the frequency) at a time until there
     * are at least that many.
     */
    public List<LocalDate> getDates(final LocalDate seed, final LocalDate periodStart, final LocalDate periodEnd, final int maxCount) {
        if (!isPlain()) {
            return byRuleDates(seed, periodStart, periodEnd, maxCount);
        }
        LocalDateTime step = seed.atStartOfDay();
        if (!hasCount()) {
            step = lastStepBefore(seed.atStartOfDay(), periodStart.atStartOfDay());
        }
        final List<LocalDate> dates = new ArrayList<>();
        int invalidCandidateCount = 0;
        LocalDate candidate = null;
        while (maxCount < 0 || dates.size() < maxCount) {
            if (this.until != null && candidate != null && candidate.isAfter(this.until)) {
                break;
            }
            if (periodEnd != null && candidate != null && candidate.isAfter(periodEnd)) {
                break;
            }
            if (hasCount() && dates.size() + invalidCandidateCount >= this.count) {
                break;
            }
            candidate = step.toLocalDate();
            if (!candidate.isBefore(seed)) {
                if (candidate.isBefore(periodStart) || !candidate.isBefore(periodEnd)) {
                    invalidCandidateCount++;
                } else if (!(hasCount() && dates.size() + invalidCandidateCount >= this.count)
                        && !(this.until != null && candidate.isAfter(this.until))) {
                    dates.add(candidate);
                }
            }
            step = increment(step);
        }
        Collections.sort(dates);
        return dates;
    }

    private List<LocalDate> byRuleDates(final LocalDate seed, final LocalDate periodStart, final LocalDate periodEnd, final int maxCount) {
        if (!periodStart.isBefore(periodEnd)) {
            return new ArrayList<>();
        }
        final List<LocalDate> all = toRecur().getDates(seed, periodStart, periodEnd.minusDays(1), -1);
        if (maxCount < 0 || all.size() <= maxCount) {
            return new ArrayList<>(all);
        }
        // whole periods, as ical4j 1.0.4 added every date of a period before counting
        final Function<LocalDate, Object> period = periodOf();
        final Object lastPeriod = period.apply(all.get(maxCount - 1));
        final List<LocalDate> dates = new ArrayList<>();
        for (final LocalDate date : all) {
            if (dates.size() >= maxCount && !period.apply(date).equals(lastPeriod)) {
                break;
            }
            dates.add(date);
        }
        return dates;
    }

    private Function<LocalDate, Object> periodOf() {
        return switch (this.frequency) {
            case "WEEKLY" -> {
                final DayOfWeek first = this.weekStartDay == null ? DayOfWeek.MONDAY : dayOfWeek(this.weekStartDay);
                yield date -> date.with(TemporalAdjusters.previousOrSame(first));
            }
            case "MONTHLY" -> date -> date.withDayOfMonth(1);
            case "YEARLY" -> date -> date.withDayOfYear(1);
            default -> date -> date;
        };
    }

    /** The last step of the rule before {@code start}, or the seed: where ical4j 1.0.4 began looking. */
    private LocalDateTime lastStepBefore(final LocalDateTime seed, final LocalDateTime start) {
        final ChronoUnit unit = unit();
        if (unit.getDuration().compareTo(ChronoUnit.WEEKS.getDuration()) <= 0 && seed.isBefore(start)) {
            // fixed-length steps: jump to the last one before start
            final long stepLength = unit.getDuration().multipliedBy(step()).toSeconds();
            final long steps = (Duration.between(seed, start).toSeconds() - 1) / stepLength;
            return seed.plus(steps * step(), unit);
        }
        LocalDateTime last = seed;
        LocalDateTime next = seed;
        while (next.isBefore(start)) {
            last = next;
            next = increment(next);
        }
        return last;
    }

    private int step() {
        return this.interval >= 1 ? this.interval : 1;
    }

    private LocalDateTime increment(final LocalDateTime date) {
        return date.plus(step(), unit());
    }

    private ChronoUnit unit() {
        return switch (this.frequency) {
            case "SECONDLY" -> ChronoUnit.SECONDS;
            case "MINUTELY" -> ChronoUnit.MINUTES;
            case "HOURLY" -> ChronoUnit.HOURS;
            case "DAILY" -> ChronoUnit.DAYS;
            case "WEEKLY" -> ChronoUnit.WEEKS;
            case "MONTHLY" -> ChronoUnit.MONTHS;
            default -> ChronoUnit.YEARS;
        };
    }

    private Recur<LocalDate> toRecur() {
        final Recur.Builder<LocalDate> builder = new Recur.Builder<LocalDate>().frequency(Frequency.valueOf(this.frequency))
                .interval(this.interval >= 1 ? this.interval : null).count(this.count >= 1 ? this.count : null).until(this.until);
        if (!this.secondList.isEmpty()) {
            builder.secondList(this.secondList);
        }
        if (!this.minuteList.isEmpty()) {
            builder.minuteList(this.minuteList);
        }
        if (!this.hourList.isEmpty()) {
            builder.hourList(this.hourList);
        }
        if (!this.dayList.isEmpty()) {
            builder.dayList(this.dayList.stream().map(WeekDay::new).toList());
        }
        if (!this.monthDayList.isEmpty()) {
            builder.monthDayList(this.monthDayList);
        }
        if (!this.yearDayList.isEmpty()) {
            builder.yearDayList(this.yearDayList);
        }
        if (!this.weekNoList.isEmpty()) {
            builder.weekNoList(this.weekNoList);
        }
        if (!this.monthList.isEmpty()) {
            builder.monthList(this.monthList.stream().map(Month::valueOf).toList());
        }
        if (!this.setPosList.isEmpty()) {
            builder.setPosList(this.setPosList);
        }
        if (this.weekStartDay != null && !this.dayList.isEmpty()) {
            builder.weekStartDay(WeekDay.getWeekDay(WeekDay.Day.valueOf(validDay(this.weekStartDay))));
        }
        return builder.build();
    }

    private static String validDay(final String day) {
        final String code = day.length() > 2 ? day.substring(day.length() - 2) : day;
        if (!DAYS.contains(code)) {
            throw new IllegalArgumentException("Invalid day: " + code);
        }
        return code;
    }

    private static DayOfWeek dayOfWeek(final String day) {
        return switch (validDay(day)) {
            case "SU" -> DayOfWeek.SUNDAY;
            case "MO" -> DayOfWeek.MONDAY;
            case "TU" -> DayOfWeek.TUESDAY;
            case "WE" -> DayOfWeek.WEDNESDAY;
            case "TH" -> DayOfWeek.THURSDAY;
            case "FR" -> DayOfWeek.FRIDAY;
            default -> DayOfWeek.SATURDAY;
        };
    }

    @Override
    public String toString() {
        return "RecurrenceRule[FREQ=" + this.frequency + ", INTERVAL=" + this.interval + ", COUNT=" + this.count + ", UNTIL=" + this.until
                + ", BYDAY=" + this.dayList + ", BYMONTHDAY=" + this.monthDayList + ", BYSETPOS=" + this.setPosList + "]";
    }
}
