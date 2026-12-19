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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.ParseException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.apache.fineract.infrastructure.core.exception.PlatformDataIntegrityException;
import org.apache.fineract.portfolio.calendar.domain.CalendarWeekDaysType;
import org.junit.Test;

/**
 * Recurrence rules on ical4j 4. The expected values are what {@link CalendarUtils} gave on ical4j 1.0.4 for the same
 * input, quirks included: stored rules and the meeting dates already generated from them must not change.
 */
public class RecurrenceRuleTest {

    @Test
    public void readsRulesAsBefore() throws ParseException {
        // rule parts are upper case; unknown and empty parts are skipped
        assertEquals("A recurrence rule MUST contain a FREQ rule part.", rejected("freq=weekly"));
        assertEquals("Invalid FREQ rule part 'FOO' in recurrence rule", rejected("FREQ=FOO"));
        assertEquals("Invalid day: mo", rejected("FREQ=WEEKLY;BYDAY=mo"));
        assertEquals("Value not in range [1..31]: 40", rejected("FREQ=MONTHLY;BYMONTHDAY=40"));
        assertEquals("Negative value not allowed: -1", rejected("FREQ=WEEKLY;BYMONTH=-1"));
        assertEquals("Missing expected token, last token: INTERVAL", rejected("FREQ=WEEKLY;INTERVAL"));
        assertThrows(NumberFormatException.class, () -> RecurrenceRule.parse("FREQ=WEEKLY;INTERVAL=x"));
        // 1.0.4 failed on a one-letter day with StringIndexOutOfBoundsException
        assertEquals("Invalid day: M", rejected("FREQ=WEEKLY;BYDAY=M"));
        assertEquals(2, CalendarUtils.getInterval("FREQ=WEEKLY;;INTERVAL=2"));
        assertEquals(-1, CalendarUtils.getInterval("FREQ=WEEKLY;FOO=BAR;BYDAY=TU"));
        assertEquals(CalendarWeekDaysType.TU, CalendarUtils.getRepeatsOnDay("FREQ=WEEKLY;FOO=BAR;BYDAY=TU"));
        assertEquals(CalendarWeekDaysType.MO, CalendarUtils.getRepeatsOnDay("FREQ=WEEKLY;BYDAY=+2MO"));

        // only an unreadable UNTIL date is a parse error
        assertThrows(ParseException.class, () -> RecurrenceRule.parse("FREQ=DAILY;UNTIL=2020"));
        assertNull(CalendarUtils.getICalRecur("FREQ=DAILY;UNTIL=2020"));
        // a date must be exactly yyyyMMdd and a real day; a date-time was read leniently, as 1.0.4 read it
        assertThrows(ParseException.class, () -> RecurrenceRule.parse("FREQ=DAILY;UNTIL=20270615xyz"));
        assertThrows(ParseException.class, () -> RecurrenceRule.parse("FREQ=DAILY;UNTIL=20270231"));
        assertEquals(day("2027-06-15"), RecurrenceRule.parse("FREQ=DAILY;UNTIL=20270615").getUntil());
        assertEquals(day("2027-06-15"), RecurrenceRule.parse("FREQ=DAILY;UNTIL=20270615T183000Zjunk").getUntil());
        assertThrows(PlatformDataIntegrityException.class, () -> CalendarUtils.getRRuleReadable(day("2024-09-05"), "FREQ=WEEKLY;UNTIL=2027"));
        assertEquals("Every 2 weeks on Tuesday, until 15 June 27",
                CalendarUtils.getRRuleReadable(day("2024-09-05"), "FREQ=WEEKLY;INTERVAL=2;BYDAY=TU;UNTIL=20270615T183000Z"));
    }

    @Test
    public void stepsAMonthlyRuleFromTheLastStep() {
        // from 31 January each step is a month after the last one, so after February the rule falls on the 28th;
        // the listed dates are moved back to the month's end, but a check of 31 March finds no meeting that day
        final LocalDate jan31 = day("2023-01-31");
        assertEquals(days("2023-01-31", "2023-02-28", "2023-03-31", "2023-04-30", "2023-05-31", "2023-06-30", "2023-07-31"),
                new ArrayList<>(CalendarUtils.getRecurringDates("FREQ=MONTHLY", jan31, jan31, day("2023-08-01"), 10, false, 0)));
        assertTrue(CalendarUtils.isValidRedurringDate("FREQ=MONTHLY", jan31, day("2023-02-28")));
        assertFalse(CalendarUtils.isValidRedurringDate("FREQ=MONTHLY", jan31, day("2023-03-31")));
        assertFalse(CalendarUtils.isValidRedurringDate("FREQ=MONTHLY", jan31, day("2023-03-28")));
        assertEquals(day("2023-03-31"), CalendarUtils.getNextRecurringDate("FREQ=MONTHLY", jan31, day("2023-03-01")));
        assertEquals(days("2025-01-31", "2025-02-28", "2025-03-31", "2025-04-30"),
                new ArrayList<>(CalendarUtils.getRecurringDates("FREQ=MONTHLY;INTERVAL=1", jan31, day("2025-01-01"), day("2025-05-01"), 10,
                        false, 0)));

        // a yearly rule from 29 February stays on the 28th, leap years included
        assertEquals(days("2016-02-29", "2017-02-28", "2018-02-28", "2019-02-28", "2020-02-28", "2021-02-28", "2022-02-28", "2023-02-28",
                "2024-02-28"),
                new ArrayList<>(CalendarUtils.getRecurringDates("FREQ=YEARLY", day("2016-02-29"), day("2016-01-01"), day("2025-01-01"), 10,
                        false, 0)));
        assertEquals(day("2020-02-28"), CalendarUtils.getNextRecurringDate("FREQ=YEARLY", day("2016-02-29"), day("2019-06-01")));
    }

    @Test
    public void keepsFortnightsInStep() {
        // weeks start on Monday unless WKST says otherwise
        assertEquals(days("2025-01-05", "2025-01-19", "2025-02-02", "2025-02-16"), new ArrayList<>(CalendarUtils
                .getRecurringDates("FREQ=WEEKLY;INTERVAL=2;BYDAY=SU", day("2025-01-01"), day("2024-12-20"), day("2025-03-01"), 10, false, 0)));
        assertEquals(days("2025-01-12", "2025-01-26", "2025-02-09", "2025-02-23"), new ArrayList<>(CalendarUtils.getRecurringDates(
                "FREQ=WEEKLY;INTERVAL=2;BYDAY=SU;WKST=SU", day("2025-01-01"), day("2024-12-20"), day("2025-03-01"), 10, false, 0)));
        assertEquals(days("2020-12-28", "2021-01-11", "2021-01-25", "2021-02-08"), new ArrayList<>(CalendarUtils
                .getRecurringDates("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO", day("2020-12-28"), day("2020-12-01"), day("2021-02-15"), 10, false, 0)));
    }

    @Test
    public void listsDatesAPeriodAtATime() {
        // a maximum count is reached a whole week (or month) at a time; the end date is left out
        assertEquals(days("2024-01-01", "2024-01-04", "2024-01-08", "2024-01-11"), new ArrayList<>(CalendarUtils
                .getRecurringDates("FREQ=WEEKLY;BYDAY=MO,TH", day("2024-01-01"), day("2024-01-01"), day("2024-03-01"), 3, false, 0)));
        assertEquals(days("2024-01-01", "2024-01-08", "2024-01-15", "2024-01-22", "2024-01-29"), new ArrayList<>(CalendarUtils
                .getRecurringDates("FREQ=MONTHLY;BYDAY=MO", day("2024-01-01"), day("2024-01-01"), day("2024-06-01"), 3, false, 0)));
        assertEquals(days("2024-01-15", "2024-02-15"), new ArrayList<>(CalendarUtils
                .getRecurringDates("FREQ=MONTHLY;BYMONTHDAY=15", day("2024-01-15"), day("2024-01-15"), day("2024-03-15"), 10, false, 0)));
        assertEquals(days("2024-01-09", "2024-01-16"), new ArrayList<>(CalendarUtils
                .getRecurringDates("FREQ=WEEKLY;BYDAY=TU;COUNT=3", day("2024-01-02"), day("2024-01-09"), day("2024-03-01"), 10, false, 0)));
        assertEquals(days("2024-01-01", "2024-01-04", "2024-01-07", "2024-01-10"), new ArrayList<>(CalendarUtils.getRecurringDates(
                "FREQ=DAILY;INTERVAL=3;UNTIL=20240110", day("2024-01-01"), day("2024-01-01"), day("2024-03-01"), 10, false, 0)));
    }

    @Test
    public void findsNthWeekdaysOfTheMonth() {
        assertEquals(days("2024-01-26", "2024-02-23", "2024-03-29", "2024-04-26"), new ArrayList<>(CalendarUtils
                .getRecurringDates("FREQ=MONTHLY;BYSETPOS=-1;BYDAY=FR", day("2024-01-01"), day("2024-01-01"), day("2024-05-01"), 10, false, 0)));
        assertEquals(days("2024-03-29", "2024-05-31"), new ArrayList<>(CalendarUtils
                .getRecurringDates("FREQ=MONTHLY;BYSETPOS=5;BYDAY=FR", day("2024-01-01"), day("2024-01-01"), day("2024-07-01"), 10, false, 0)));
        assertEquals(days("2024-01-19", "2024-02-16", "2024-03-22"), new ArrayList<>(CalendarUtils
                .getRecurringDates("FREQ=MONTHLY;BYSETPOS=-2;BYDAY=FR", day("2024-01-01"), day("2024-01-01"), day("2024-04-01"), 10, false, 0)));
        assertEquals(days("2024-01-31", "2024-03-31", "2024-05-31", "2024-07-31", "2024-09-30", "2024-11-30"),
                new ArrayList<>(CalendarUtils.getRecurringDates("FREQ=MONTHLY;INTERVAL=2;BYMONTHDAY=-1", day("2024-01-01"), day("2024-01-01"),
                        day("2024-12-01"), 10, false, 0)));
    }

    @Test
    public void followsTheLoanFrequencyFromADailyOrWeeklyMeeting() {
        assertEquals(day("2024-02-01"),
                CalendarUtils.getNextRepaymentMeetingDate("FREQ=DAILY", day("2024-01-01"), day("2024-01-31"), 1, "MONTHLY", false, 0));
        assertEquals(day("2024-01-31"), CalendarUtils.getNextRepaymentMeetingDate("FREQ=WEEKLY;BYDAY=WE", day("2024-01-03"),
                day("2024-01-03"), 1, "MONTHLY", false, 0));
    }

    @Test
    public void onlyRecurrenceRuleUsesIcal4j() throws IOException {
        // so that a later ical4j upgrade, and its differences from 1.0.4, stay in one class
        final Path root = Paths.get("src/main");
        assertTrue("run from the fineract-provider directory", Files.isDirectory(root));
        final List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile).filter(p -> !p.getFileName().toString().equals("RecurrenceRule.java")).forEach(p -> {
                try {
                    if (new String(Files.readAllBytes(p), StandardCharsets.UTF_8).contains("net.fortuna")) {
                        offenders.add(root.relativize(p).toString());
                    }
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        assertTrue("These files use ical4j directly; go through RecurrenceRule: " + offenders, offenders.isEmpty());
    }

    private static String rejected(final String rule) {
        return assertThrows(IllegalArgumentException.class, () -> RecurrenceRule.parse(rule)).getMessage();
    }

    private static LocalDate day(final String isoDate) {
        return LocalDate.parse(isoDate);
    }

    private static List<LocalDate> days(final String... isoDates) {
        final List<LocalDate> days = new ArrayList<>();
        Arrays.stream(isoDates).map(LocalDate::parse).forEach(days::add);
        return days;
    }
}
