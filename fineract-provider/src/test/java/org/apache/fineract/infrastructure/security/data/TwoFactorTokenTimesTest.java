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
package org.apache.fineract.infrastructure.security.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Random;
import java.util.TimeZone;

import org.apache.fineract.infrastructure.core.domain.FineractPlatformTenant;
import org.apache.fineract.infrastructure.core.service.DateUtils;
import org.apache.fineract.infrastructure.core.service.ThreadLocalContextUtil;
import org.apache.fineract.infrastructure.security.domain.TFAccessToken;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Two-factor tokens moved from Joda-Time to java.time. Their times are the tenant's wall-clock time read in the
 * server's zone (as the Joda code made them); these tests pin that and the times in the OTP message.
 */
public class TwoFactorTokenTimesTest {

    private FineractPlatformTenant originalTenant;
    private TimeZone originalZone;

    @Before
    public void tenantAheadOfTheServer() {
        this.originalTenant = ThreadLocalContextUtil.getTenant();
        this.originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        org.joda.time.DateTimeZone.setDefault(org.joda.time.DateTimeZone.UTC);
        ThreadLocalContextUtil.setTenant(new FineractPlatformTenant(1L, "default", "default", "Asia/Kolkata", null));
    }

    @After
    public void restore() {
        if (this.originalTenant == null) {
            ThreadLocalContextUtil.clearTenant();
        } else {
            ThreadLocalContextUtil.setTenant(this.originalTenant);
        }
        TimeZone.setDefault(this.originalZone);
        org.joda.time.DateTimeZone.setDefault(org.joda.time.DateTimeZone.forTimeZone(this.originalZone));
    }

    @Test
    public void otpRequestTimeIsTheTenantsWallClockInTheServerZone() {
        final long joda = jodaTenantNowMillis();
        final OTPRequest request = OTPRequest.create("123456", 300, false, null);
        final long millis = request.getMetadata().getRequestTime().toEpochMilli();
        assertTrue("request time " + millis + " vs Joda " + joda, Math.abs(millis - joda) < 2000);
        assertTrue(request.isValid());
    }

    @Test
    public void otpRequestExpiresAfterItsLiveTime() {
        final OTPMetadata metadata = new OTPMetadata(Instant.now().minusSeconds(301), 300, false, null);
        assertFalse(new OTPRequest("123456", metadata).isValid());
        final OTPMetadata fresh = new OTPMetadata(Instant.now().minusSeconds(299), 300, false, null);
        assertTrue(new OTPRequest("123456", fresh).isValid());
    }

    @Test
    public void accessTokenIsValidForItsLiveTime() {
        final TFAccessToken token = TFAccessToken.create("token", null, 3600);
        assertTrue(token.isValid());
        final AccessTokenData data = token.toTokenData();
        assertEquals(3600_000L, data.getValidTo().toEpochMilli() - data.getValidFrom().toEpochMilli());
        final long joda = jodaTenantNowMillis();
        assertTrue(Math.abs(data.getValidFrom().toEpochMilli() - joda) < 2000);
        assertEquals(DateUtils.toJavaLocalDateTime(java.util.Date.from(data.getValidFrom())), token.getValidFromDate());

        token.setEnabled(false);
        assertFalse(token.isValid());
    }

    @Test
    public void messageTimesFormatLikeJoda() {
        final DateTimeFormatter time = DateTimeFormatter.ofPattern("HH:mm:ss");
        final DateTimeFormatter date = DateTimeFormatter.ofPattern("dd.MM.yyyy");
        final org.joda.time.format.DateTimeFormatter jodaTime = org.joda.time.format.DateTimeFormat.forPattern("HH:mm:ss");
        final org.joda.time.format.DateTimeFormatter jodaDate = org.joda.time.format.DateTimeFormat.forPattern("dd.MM.yyyy");
        final Random random = new Random(42);
        for (int i = 0; i < 500; i++) {
            final Instant instant = Instant.ofEpochSecond(random.nextInt(Integer.MAX_VALUE));
            final LocalDateTime local = LocalDateTime.ofInstant(instant, ZoneId.systemDefault());
            final org.joda.time.LocalDateTime jodaLocal = new org.joda.time.DateTime(instant.toEpochMilli()).toLocalDateTime();
            assertEquals(jodaLocal.toLocalTime().toString(jodaTime), local.toLocalTime().format(time));
            assertEquals(jodaLocal.toLocalDate().toString(jodaDate), local.toLocalDate().format(date));
        }
    }

    /** What the Joda code took as the tenant's now: the tenant's wall clock, read in the server's zone. */
    private static long jodaTenantNowMillis() {
        return new org.joda.time.LocalDateTime(org.joda.time.DateTimeZone.forID("Asia/Kolkata")).toDateTime().getMillis();
    }
}
