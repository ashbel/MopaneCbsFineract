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
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.fineract.portfolio.common.domain.PeriodFrequencyType;
import org.junit.Test;

/**
 * Meeting dates from recurrence rules, on java.time. The expected values are what the Joda-Time version of
 * {@link CalendarUtils} gave for the same input.
 */
public class CalendarUtilsDatesTest {

    private static final LocalDate JAN_31 = LocalDate.of(2024, 1, 31);

    @Test
    public void keepsAMonthlySeedOnTheLastDaysOfTheMonth() {
        assertEquals(LocalDate.of(2024, 2, 29), CalendarUtils.adjustDate(LocalDate.of(2024, 2, 28), JAN_31, PeriodFrequencyType.MONTHS));
        assertEquals(LocalDate.of(2023, 2, 28), CalendarUtils.adjustDate(LocalDate.of(2023, 2, 28), JAN_31, PeriodFrequencyType.MONTHS));
        assertEquals(LocalDate.of(2024, 3, 31), CalendarUtils.adjustDate(LocalDate.of(2024, 3, 28), JAN_31, PeriodFrequencyType.MONTHS));
        assertEquals(LocalDate.of(2024, 4, 30), CalendarUtils.adjustDate(LocalDate.of(2024, 4, 28), JAN_31, PeriodFrequencyType.MONTHS));
        assertEquals(LocalDate.of(2024, 4, 30),
                CalendarUtils.adjustDate(LocalDate.of(2024, 4, 28), LocalDate.of(2024, 1, 30), PeriodFrequencyType.MONTHS));

        assertEquals(dates("2024-01-31", "2024-02-29", "2024-03-31", "2024-04-30", "2024-05-31"),
                new ArrayList<>(CalendarUtils.getRecurringDates("FREQ=MONTHLY", JAN_31, JAN_31, LocalDate.of(2024, 6, 1), 10, false, 0)));
        assertEquals(LocalDate.of(2024, 2, 29), CalendarUtils.getNextRecurringDate("FREQ=MONTHLY", JAN_31, LocalDate.of(2024, 2, 1)));
    }

    @Test
    public void listsMeetingsUpToTheEndDate() {
        // the end date itself is left out
        assertEquals(dates("2024-01-02", "2024-01-09", "2024-01-16"), new ArrayList<>(CalendarUtils.getRecurringDates(
                "FREQ=WEEKLY;BYDAY=TU", LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 23), 10, false, 0)));
        assertTrue(CalendarUtils.isValidRedurringDate("FREQ=WEEKLY;BYDAY=TU", LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 16)));
        assertFalse(CalendarUtils.isValidRedurringDate("FREQ=WEEKLY;BYDAY=TU", LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 17)));
        assertEquals(LocalDate.of(2024, 1, 16), CalendarUtils.getNextRepaymentMeetingDate("FREQ=WEEKLY;BYDAY=TU", LocalDate.of(2024, 1, 2),
                LocalDate.of(2024, 1, 2), 2, "WEEKLY", false, 0));
    }

    @Test
    public void movesMeetingsOffTheFirstOfTheMonthWhenSoSet() {
        final LocalDate jan1 = LocalDate.of(2024, 1, 1);
        assertEquals(dates("2024-01-04", "2024-02-04", "2024-03-04", "2024-04-04"),
                new ArrayList<>(CalendarUtils.getRecurringDates("FREQ=MONTHLY", jan1, jan1, LocalDate.of(2024, 4, 2), 10, true, 3)));
        assertTrue(CalendarUtils.isValidRedurringDate("FREQ=MONTHLY", jan1, LocalDate.of(2024, 2, 4), true, 3));
        assertFalse(CalendarUtils.isValidRedurringDate("FREQ=MONTHLY", jan1, LocalDate.of(2024, 2, 1), true, 3));
        assertEquals(LocalDate.of(2024, 3, 4), CalendarUtils.adjustRecurringDate(LocalDate.of(2024, 3, 1), 3));
        assertEquals(LocalDate.of(2024, 3, 2), CalendarUtils.adjustRecurringDate(LocalDate.of(2024, 3, 2), 3));
    }

    @Test
    public void describesARule() {
        // a two-digit year, as Joda's "YY" wrote it
        assertEquals("Every 2 weeks on Tuesday, until 15 June 27",
                CalendarUtils.getRRuleReadable(LocalDate.of(2024, 9, 5), "FREQ=WEEKLY;INTERVAL=2;BYDAY=TU;UNTIL=20270615"));
        assertEquals("Monthly on second tuesday", CalendarUtils.getRRuleReadable(LocalDate.of(2024, 9, 5), "FREQ=MONTHLY;BYSETPOS=2;BYDAY=TU"));
        assertEquals("Monthly on day 5", CalendarUtils.getRRuleReadable(LocalDate.of(2024, 9, 5), "FREQ=MONTHLY"));
    }

    private static List<LocalDate> dates(final String... isoDates) {
        final List<LocalDate> dates = new ArrayList<>();
        Arrays.stream(isoDates).map(LocalDate::parse).forEach(dates::add);
        return dates;
    }
}
