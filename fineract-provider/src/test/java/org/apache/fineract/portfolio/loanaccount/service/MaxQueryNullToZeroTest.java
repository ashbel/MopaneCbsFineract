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
package org.apache.fineract.portfolio.loanaccount.service;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;

import org.apache.fineract.portfolio.loanaccount.loanschedule.service.LoanScheduleHistoryReadPlatformServiceImpl;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * {@code SELECT MAX(...)} over no rows returns SQL NULL. The pre-upgrade {@code queryForInt} turned that into 0, and
 * callers still expect 0. With {@code queryForObject(..., Integer.class)} it came back null, so disbursing a loan with
 * no schedule history threw an NPE in {@code createLoanScheduleArchive} on {@code version + 1}.
 */
public class MaxQueryNullToZeroTest {

    private JdbcTemplate jdbcTemplate;

    @Before
    public void setUp() {
        this.jdbcTemplate = mock(JdbcTemplate.class);
    }

    @Test
    public void scheduleHistoryVersionIsZeroWithoutHistory() throws Exception {
        LoanScheduleHistoryReadPlatformServiceImpl service = withJdbcTemplate(LoanScheduleHistoryReadPlatformServiceImpl.class);
        when(this.jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(null);

        assertEquals(Integer.valueOf(0), service.fetchCurrentVersionNumber(7L));
    }

    @Test
    public void scheduleHistoryVersionIsReturnedWhenPresent() throws Exception {
        LoanScheduleHistoryReadPlatformServiceImpl service = withJdbcTemplate(LoanScheduleHistoryReadPlatformServiceImpl.class);
        when(this.jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(3);

        assertEquals(Integer.valueOf(3), service.fetchCurrentVersionNumber(7L));
    }

    @Test
    public void clientLoanCounterIsZeroForFirstLoan() throws Exception {
        LoanReadPlatformServiceImpl service = withJdbcTemplate(LoanReadPlatformServiceImpl.class);
        when(this.jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(null);

        assertEquals(Integer.valueOf(0), service.retriveLoanCounter(1L, 2L));
    }

    @Test
    public void groupLoanCounterIsZeroForFirstLoan() throws Exception {
        LoanReadPlatformServiceImpl service = withJdbcTemplate(LoanReadPlatformServiceImpl.class);
        when(this.jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(null);

        assertEquals(Integer.valueOf(0), service.retriveLoanCounter(1L, 2, 3L));
    }

    @Test
    public void loanCounterIsReturnedWhenPresent() throws Exception {
        LoanReadPlatformServiceImpl service = withJdbcTemplate(LoanReadPlatformServiceImpl.class);
        when(this.jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(4);

        assertEquals(Integer.valueOf(4), service.retriveLoanCounter(1L, 2L));
        assertEquals(Integer.valueOf(4), service.retriveLoanCounter(1L, 2, 3L));
    }

    private <T> T withJdbcTemplate(Class<T> type) throws Exception {
        T service = mock(type, Mockito.CALLS_REAL_METHODS);
        Field field = type.getDeclaredField("jdbcTemplate");
        field.setAccessible(true);
        field.set(service, this.jdbcTemplate);
        return service;
    }
}
