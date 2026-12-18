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
package org.apache.fineract.organisation.workingdays.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import org.apache.fineract.organisation.holiday.domain.Holiday;
import org.apache.fineract.organisation.holiday.service.HolidayUtil;
import org.apache.fineract.organisation.workingdays.service.WorkingDaysUtil;
import org.junit.Test;

/** How holidays and working days move a date, on java.time. */
public class HolidayAndWorkingDayDatesTest {

    private static final String WEEKDAYS = "FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,TU,WE,TH,FR";

    // a Saturday and the days around it
    private static final LocalDate FRIDAY = LocalDate.of(2018, 4, 27);
    private static final LocalDate SATURDAY = LocalDate.of(2018, 4, 28);
    private static final LocalDate MONDAY = LocalDate.of(2018, 4, 30);
    private static final LocalDate NEXT_MEETING = LocalDate.of(2018, 5, 5);

    @Test
    public void movesADateOffANonWorkingDay() {
        assertTrue(WorkingDaysUtil.isWorkingDay(workingDays(RepaymentRescheduleType.SAME_DAY), FRIDAY));
        assertTrue(WorkingDaysUtil.isNonWorkingDay(workingDays(RepaymentRescheduleType.SAME_DAY), SATURDAY));

        assertEquals(SATURDAY, offset(RepaymentRescheduleType.SAME_DAY, SATURDAY));
        assertEquals(MONDAY, offset(RepaymentRescheduleType.MOVE_TO_NEXT_WORKING_DAY, SATURDAY));
        assertEquals(FRIDAY, offset(RepaymentRescheduleType.MOVE_TO_PREVIOUS_WORKING_DAY, SATURDAY));
        assertEquals(NEXT_MEETING, offset(RepaymentRescheduleType.MOVE_TO_NEXT_REPAYMENT_MEETING_DAY, SATURDAY));
        // a working day stays
        assertEquals(FRIDAY, offset(RepaymentRescheduleType.MOVE_TO_NEXT_WORKING_DAY, FRIDAY));
    }

    @Test
    public void findsTheHolidayADateFallsIn() {
        final Holiday mayDay = holiday(LocalDate.of(2018, 4, 30), LocalDate.of(2018, 5, 2), LocalDate.of(2018, 5, 4));
        final List<Holiday> holidays = Arrays.asList(mayDay);

        for (final LocalDate date : Arrays.asList(LocalDate.of(2018, 4, 30), LocalDate.of(2018, 5, 1), LocalDate.of(2018, 5, 2))) {
            assertTrue(date.toString(), HolidayUtil.isHoliday(date, holidays));
            assertSame(mayDay, HolidayUtil.getApplicableHoliday(date, holidays));
            assertEquals(LocalDate.of(2018, 5, 4), HolidayUtil.getRepaymentRescheduleDateToIfHoliday(date, holidays));
        }
        for (final LocalDate date : Arrays.asList(LocalDate.of(2018, 4, 29), LocalDate.of(2018, 5, 3))) {
            assertFalse(date.toString(), HolidayUtil.isHoliday(date, holidays));
            assertNull(HolidayUtil.getApplicableHoliday(date, holidays));
            assertEquals(date, HolidayUtil.getRepaymentRescheduleDateToIfHoliday(date, holidays));
        }
    }

    private static LocalDate offset(final RepaymentRescheduleType type, final LocalDate date) {
        return WorkingDaysUtil.getOffSetDateIfNonWorkingDay(date, NEXT_MEETING, workingDays(type));
    }

    private static WorkingDays workingDays(final RepaymentRescheduleType type) {
        return new WorkingDays(WEEKDAYS, type.getValue(), false, false);
    }

    private static Holiday holiday(final LocalDate from, final LocalDate to, final LocalDate rescheduledTo) {
        final Holiday holiday = mock(Holiday.class);
        when(holiday.getFromDateLocalDate()).thenReturn(from);
        when(holiday.getToDateLocalDate()).thenReturn(to);
        when(holiday.getRepaymentsRescheduledToLocalDate()).thenReturn(rescheduledTo);
        return holiday;
    }
}
