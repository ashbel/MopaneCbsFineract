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
package org.apache.fineract.infrastructure.jobs.service;

import static org.junit.Assert.assertEquals;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import org.junit.Test;
import org.quartz.CronTrigger;
import org.quartz.JobDetail;
import org.springframework.scheduling.quartz.CronTriggerFactoryBean;
import org.springframework.scheduling.quartz.JobDetailFactoryBean;

/**
 * When scheduled jobs fire, for cron expressions built into triggers the way {@link JobRegisterServiceImpl} builds them.
 * The expected times are what Quartz 2.3.2 gave. Quartz 2.5.0 to 2.5.2 skip runs of nearest-weekday ({@code W})
 * schedules, so an upgrade to 2.5 must wait until these pass on it.
 */
public class CronScheduleTest {

    private static final String[] ZONES = { "Asia/Kolkata", "America/New_York" };

    @Test
    public void shippedJobSchedulesFireAsBefore() throws Exception {
        for (final String zone : ZONES) {
            assertFires(zone, "0 0 0 1/1 * ? *", "2024-02-28 10:00:00", "2024-02-29 00:00:00", "2024-03-01 00:00:00", "2024-03-02 00:00:00");
            assertFires(zone, "0 1 0 1/1 * ? *", "2024-12-31 23:59:00", "2025-01-01 00:01:00", "2025-01-02 00:01:00", "2025-01-03 00:01:00");
            assertFires(zone, "0 0 5 1/1 * ? *", "2024-03-09 06:00:00", "2024-03-10 05:00:00", "2024-03-11 05:00:00", "2024-03-12 05:00:00");
            assertFires(zone, "0 0/15 * * * ?", "2024-01-01 23:50:00", "2024-01-02 00:00:00", "2024-01-02 00:15:00", "2024-01-02 00:30:00");
            assertFires(zone, "0 20 22 1/1 * ? *", "2024-02-29 22:20:00", "2024-03-01 22:20:00", "2024-03-02 22:20:00", "2024-03-03 22:20:00");
            assertFires(zone, "0 0 12 * * ?", "2024-06-30 12:00:01", "2024-07-01 12:00:00", "2024-07-02 12:00:00", "2024-07-03 12:00:00");
        }
    }

    @Test
    public void nearestWeekdaySchedulesFireAsBefore() throws Exception {
        for (final String zone : ZONES) {
            // 1 January 2028 is a Saturday: the first weekday is Monday the 3rd (Quartz 2.5.2 skips to 1 February)
            assertFires(zone, "0 0 0 1W * ?", "2028-01-01 12:00:00", "2028-01-03 00:00:00", "2028-02-01 00:00:00", "2028-03-01 00:00:00");
            // 12 January 2014 is a Sunday: every minute of Monday the 13th (Quartz 2.5.2 skips to 12 February)
            assertFires(zone, "0 * * 12W 1,2 ?", "2014-01-13 00:00:30", "2014-01-13 00:01:00", "2014-01-13 00:02:00", "2014-01-13 00:03:00");
            assertFires(zone, "0 0 1 LW * ?", "2024-08-30 02:00:00", "2024-09-30 01:00:00", "2024-10-31 01:00:00", "2024-11-29 01:00:00");
        }
    }

    private static void assertFires(final String zone, final String cronExpression, final String after, final String... expected)
            throws ParseException {
        final TimeZone timeZone = TimeZone.getTimeZone(zone);
        final SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        format.setTimeZone(timeZone);

        final JobDetailFactoryBean jobDetailFactoryBean = new JobDetailFactoryBean();
        jobDetailFactoryBean.setName("job");
        jobDetailFactoryBean.setGroup("group");
        jobDetailFactoryBean.setJobClass(org.quartz.Job.class);
        jobDetailFactoryBean.afterPropertiesSet();
        final JobDetail jobDetail = jobDetailFactoryBean.getObject();

        final CronTriggerFactoryBean triggerFactoryBean = new CronTriggerFactoryBean();
        triggerFactoryBean.setName("trigger");
        triggerFactoryBean.setGroup("group");
        triggerFactoryBean.setJobDetail(jobDetail);
        triggerFactoryBean.setTimeZone(timeZone);
        triggerFactoryBean.setCronExpression(cronExpression);
        triggerFactoryBean.setStartTime(format.parse("2000-01-01 00:00:00"));
        triggerFactoryBean.afterPropertiesSet();
        final CronTrigger trigger = triggerFactoryBean.getObject();

        final List<String> fires = new ArrayList<>();
        Date time = format.parse(after);
        for (int i = 0; i < expected.length; i++) {
            time = trigger.getFireTimeAfter(time);
            fires.add(format.format(time));
        }
        assertEquals(zone + " " + cronExpression, List.of(expected), fires);
    }
}
