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
package org.apache.fineract.spm.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.Optional;
import java.util.TimeZone;

import org.apache.fineract.infrastructure.core.domain.FineractPlatformTenant;
import org.apache.fineract.infrastructure.core.service.DateUtils;
import org.apache.fineract.infrastructure.core.service.ThreadLocalContextUtil;
import org.apache.fineract.infrastructure.security.service.PlatformSecurityContext;
import org.apache.fineract.spm.domain.Survey;
import org.apache.fineract.spm.domain.SurveyValidator;
import org.apache.fineract.spm.repository.SurveyRepository;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Replacing a survey must leave no gap: the old one stops one millisecond before the new one starts, even when the
 * server's date and the tenant's date differ.
 */
public class SpmServiceTest {

    private TimeZone originalZone;
    private org.joda.time.DateTimeZone originalJodaZone;
    private FineractPlatformTenant originalTenant;

    @Before
    public void serverAndTenantOnDifferentDays() {
        this.originalZone = TimeZone.getDefault();
        this.originalJodaZone = org.joda.time.DateTimeZone.getDefault();
        this.originalTenant = ThreadLocalContextUtil.getTenant();
        // UTC-12 and UTC+14 are 26 hours apart, so the two dates differ whatever the time of day.
        TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT+12"));
        org.joda.time.DateTimeZone.setDefault(org.joda.time.DateTimeZone.forID("Etc/GMT+12"));
        ThreadLocalContextUtil.setTenant(new FineractPlatformTenant(1L, "default", "default", "Pacific/Kiritimati", null));
    }

    @After
    public void restore() {
        TimeZone.setDefault(this.originalZone);
        org.joda.time.DateTimeZone.setDefault(this.originalJodaZone);
        if (this.originalTenant == null) {
            ThreadLocalContextUtil.clearTenant();
        } else {
            ThreadLocalContextUtil.setTenant(this.originalTenant);
        }
    }

    @Test
    public void aReplacedSurveyEndsJustBeforeItsReplacementStarts() {
        assertNotEquals(java.time.LocalDate.now(), DateUtils.getJavaLocalDateOfTenant());

        final SurveyRepository repository = mock(SurveyRepository.class);
        final Survey previous = new Survey();
        previous.setKey("ppi");
        when(repository.findByKey(any(), any())).thenReturn(previous);
        when(repository.findById(any())).thenReturn(Optional.of(previous));
        final SpmService service = new SpmService(mock(PlatformSecurityContext.class), repository, mock(SurveyValidator.class));

        final Survey replacement = new Survey();
        replacement.setKey("ppi");
        service.createSurvey(replacement);

        final Date startOfTenantToday = DateUtils.toDateAtStartOfDay(DateUtils.getJavaLocalDateOfTenant());
        assertEquals(startOfTenantToday, replacement.getValidFrom());
        assertEquals(startOfTenantToday.getTime() - 1, previous.getValidTo().getTime());
        assertEquals(DateUtils.toDateAtStartOfDay(DateUtils.getJavaLocalDateOfTenant().plusYears(100)), replacement.getValidTo());
    }
}
