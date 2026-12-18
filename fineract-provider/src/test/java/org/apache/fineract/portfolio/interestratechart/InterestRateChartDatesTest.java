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
package org.apache.fineract.portfolio.interestratechart;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.apache.fineract.portfolio.interestratechart.domain.InterestRateChartFields;
import org.apache.fineract.portfolio.interestratechart.domain.InterestRateChartSlabFields;
import org.apache.fineract.portfolio.savings.SavingsPeriodFrequencyType;
import org.junit.Test;

/**
 * The date logic of interest rate charts, which moved from Joda-Time to java.time: a slab's deposit period, the chart a
 * date falls in, and whether two charts overlap.
 */
public class InterestRateChartDatesTest {

    @Test
    public void depositPeriodCountsAsJodaTimeDid() {
        // a month or year that ends on a shorter month's last day is whole, as Joda's monthsBetween and yearsBetween counted it
        assertEquals(Integer.valueOf(1), slab(SavingsPeriodFrequencyType.MONTHS).depositPeriod(day(2020, 1, 31), day(2020, 2, 29)));
        assertEquals(Integer.valueOf(0), slab(SavingsPeriodFrequencyType.MONTHS).depositPeriod(day(2020, 1, 15), day(2020, 2, 14)));
        assertEquals(Integer.valueOf(1), slab(SavingsPeriodFrequencyType.YEARS).depositPeriod(day(2020, 2, 29), day(2021, 2, 28)));
        assertEquals(Integer.valueOf(29), slab(SavingsPeriodFrequencyType.DAYS).depositPeriod(day(2020, 1, 31), day(2020, 2, 29)));
        assertEquals(Integer.valueOf(4), slab(SavingsPeriodFrequencyType.WEEKS).depositPeriod(day(2020, 1, 31), day(2020, 2, 29)));
    }

    @Test
    public void chartAppliesToTheDaysItCovers() {
        final InterestRateChartFields chart = chart(day(2020, 1, 1), day(2020, 12, 31));
        assertTrue(chart.isApplicableChartFor(day(2020, 1, 1)));
        assertTrue(chart.isApplicableChartFor(day(2020, 12, 31)));
        assertFalse(chart.isApplicableChartFor(day(2019, 12, 31)));
        assertFalse(chart.isApplicableChartFor(day(2021, 1, 1)));
    }

    @Test
    public void chartsOverlapWhenOneHasADayOfTheOther() {
        final InterestRateChartFields year2020 = chart(day(2020, 1, 1), day(2020, 12, 31));
        assertTrue(year2020.isOverlapping(chart(day(2020, 12, 31), day(2021, 6, 30))));
        assertTrue(year2020.isOverlapping(chart(day(2020, 3, 1), day(2020, 4, 1))));
        assertTrue(chart(day(2020, 3, 1), day(2020, 4, 1)).isOverlapping(year2020));
        assertFalse(year2020.isOverlapping(chart(day(2021, 1, 1), day(2021, 6, 30))));
        assertFalse(year2020.isFromDateAfterToDate());
        assertTrue(chart(day(2021, 1, 1), day(2020, 12, 31)).isFromDateAfterToDate());
    }

    private static InterestRateChartSlabFields slab(final SavingsPeriodFrequencyType periodType) {
        return InterestRateChartSlabFields.createNew("slab", periodType, 1, 100, null, null, BigDecimal.ONE, "USD");
    }

    private static InterestRateChartFields chart(final LocalDate from, final LocalDate end) {
        return InterestRateChartFields.createNew("chart", null, from, end, false);
    }

    private static LocalDate day(final int year, final int month, final int day) {
        return LocalDate.of(year, month, day);
    }
}
