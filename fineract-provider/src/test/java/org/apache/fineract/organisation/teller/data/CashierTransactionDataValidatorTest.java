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
package org.apache.fineract.organisation.teller.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.fineract.infrastructure.core.domain.FineractPlatformTenant;
import org.apache.fineract.infrastructure.core.service.DateUtils;
import org.apache.fineract.infrastructure.core.service.RoutingDataSource;
import org.apache.fineract.infrastructure.core.service.ThreadLocalContextUtil;
import org.apache.fineract.organisation.staff.domain.Staff;
import org.apache.fineract.organisation.teller.service.TellerManagementReadPlatformService;
import org.apache.fineract.useradministration.domain.AppUser;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The SQL that finds the cashier on duty when a loan is disbursed. It compares the tenant's time of day with the
 * cashier's hours using MySQL's TIME(), which needs a plain HH:mm:ss: given the ISO date-time with an offset sent
 * before, MySQL 5.5 read 2026-12-17T10:15:00.000Z as 00:20:26, so part-day cashiers were never found.
 */
public class CashierTransactionDataValidatorTest {

    private FineractPlatformTenant originalTenant;

    @Before
    public void tenantAheadOfTheServer() {
        this.originalTenant = ThreadLocalContextUtil.getTenant();
        ThreadLocalContextUtil.setTenant(new FineractPlatformTenant(1L, "default", "default", "Pacific/Kiritimati", null));
    }

    @After
    public void restoreTenant() {
        if (this.originalTenant == null) {
            ThreadLocalContextUtil.clearTenant();
        } else {
            ThreadLocalContextUtil.setTenant(this.originalTenant);
        }
    }

    @Test
    public void comparesTheTenantsTimeOfDayAsPlainTime() throws Exception {
        final CashierTransactionDataValidator validator = new CashierTransactionDataValidator(
                mock(TellerManagementReadPlatformService.class), mock(RoutingDataSource.class));
        final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class))).thenThrow(new EmptyResultDataAccessException(1));
        final Field field = CashierTransactionDataValidator.class.getDeclaredField("jdbcTemplate");
        field.setAccessible(true);
        field.set(validator, jdbcTemplate);

        final Staff staff = mock(Staff.class);
        when(staff.getId()).thenReturn(7L);
        final AppUser user = mock(AppUser.class);
        when(user.getStaff()).thenReturn(staff);

        final LocalDateTime before = DateUtils.getJavaLocalDateTimeOfTenant();
        validator.validateOnLoanDisbursal(user, "USD", BigDecimal.TEN);

        final ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).queryForObject(sql.capture(), eq(Long.class));
        assertTrue(sql.getValue(), sql.getValue().contains("c.staff_id = 7"));
        assertTrue(sql.getValue(), sql.getValue().contains("'" + before.toLocalDate() + "' BETWEEN c.start_date AND c.end_date"));

        final Matcher time = Pattern.compile("TIME\\('([^']*)'\\) BETWEEN TIME\\(c.start_time\\)").matcher(sql.getValue());
        assertTrue(sql.getValue(), time.find());
        assertTrue(time.group(1), time.group(1).matches("\\d\\d:\\d\\d:\\d\\d"));
        final long apart = Duration.between(before.toLocalTime(), LocalTime.parse(time.group(1))).abs().getSeconds();
        assertTrue(time.group(1) + " is not the tenant's time " + before, apart < 5 || apart > 24 * 3600 - 5);
        assertEquals(1, Pattern.compile("TIME\\('").matcher(sql.getValue()).results().count());
    }
}
