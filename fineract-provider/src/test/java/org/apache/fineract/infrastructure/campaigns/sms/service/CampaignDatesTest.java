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
package org.apache.fineract.infrastructure.campaigns.sms.service;

import static org.junit.Assert.assertEquals;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Random;

import org.apache.fineract.infrastructure.campaigns.helper.CampaignTriggerTime;
import org.apache.fineract.portfolio.calendar.service.CalendarUtils;
import org.junit.Test;

/**
 * Dates of SMS and email campaigns after the move from Joda-Time to java.time: when a scheduled campaign next fires,
 * and how transaction dates read in campaign messages.
 */
public class CampaignDatesTest {

    @Test
    public void firesAtTheTimeOfDayTheRecurrenceStarts() {
        // the old code printed "2026-12-23 9:5:7" and parsed it back with "yyyy-MM-dd HH:mm:ss", dropping the millis
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 5, 7), CampaignTriggerTime.atTimeOfRecurrenceStart(LocalDate.of(2026, 12, 23),
                LocalDateTime.of(2026, 12, 20, 9, 5, 7, 123_000_000)));
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 0), CampaignTriggerTime.atTimeOfRecurrenceStart(LocalDate.of(2027, 1, 1),
                LocalDateTime.of(2026, 12, 17, 0, 0)));
    }

    @Test
    public void findsTheNextRecurrenceLikeTheJodaVersion() {
        // the dates a scheduled campaign and a report mailing job got on the old code
        assertEquals(LocalDate.of(2026, 12, 23),
                CalendarUtils.getNextRecurringDate("FREQ=WEEKLY;BYDAY=WE", LocalDate.of(2026, 12, 17), LocalDate.of(2026, 12, 17)));
        assertEquals(LocalDate.of(2026, 12, 18),
                CalendarUtils.getNextRecurringDate("FREQ=DAILY", LocalDate.of(2026, 12, 17), LocalDate.of(2026, 12, 17)));
        final Random random = new Random(11);
        final String[] rules = { "FREQ=DAILY", "FREQ=WEEKLY;BYDAY=SA", "FREQ=MONTHLY;INTERVAL=1;BYMONTHDAY=31",
                "FREQ=MONTHLY;BYDAY=2TU", "FREQ=YEARLY" };
        for (int i = 0; i < 500; i++) {
            final LocalDate seed = LocalDate.of(2000 + random.nextInt(40), 1 + random.nextInt(12), 1 + random.nextInt(28));
            final LocalDate start = seed.plusDays(random.nextInt(400));
            final String rule = rules[random.nextInt(rules.length)];
            final org.joda.time.LocalDate joda = CalendarUtils.getNextRecurringDate(rule,
                    new org.joda.time.LocalDate(seed.getYear(), seed.getMonthValue(), seed.getDayOfMonth()),
                    new org.joda.time.LocalDate(start.getYear(), start.getMonthValue(), start.getDayOfMonth()));
            assertEquals(rule + " " + seed + " " + start, joda.toString(),
                    CalendarUtils.getNextRecurringDate(rule, seed, start).toString());
        }
    }

    @Test
    public void writesMessageDatesLikeJoda() {
        final org.joda.time.format.DateTimeFormatter jodaDate = org.joda.time.format.DateTimeFormat.forPattern("MMM:d:yyyy");
        final org.joda.time.format.DateTimeFormatter jodaTime = org.joda.time.format.DateTimeFormat.forPattern("HH:mm");
        final Random random = new Random(3);
        for (int i = 0; i < 500; i++) {
            final LocalDateTime dateTime = LocalDateTime.of(1990 + random.nextInt(60), 1 + random.nextInt(12), 1 + random.nextInt(28),
                    random.nextInt(24), random.nextInt(60), random.nextInt(60));
            final org.joda.time.LocalDateTime joda = new org.joda.time.LocalDateTime(dateTime.getYear(), dateTime.getMonthValue(),
                    dateTime.getDayOfMonth(), dateTime.getHour(), dateTime.getMinute(), dateTime.getSecond());
            assertEquals(joda.toLocalDate().toString(jodaDate), dateTime.format(SmsCampaignDomainServiceImpl.MESSAGE_DATE));
            assertEquals(joda.toLocalTime().toString(jodaTime), dateTime.format(SmsCampaignDomainServiceImpl.MESSAGE_TIME));
        }
    }
}
