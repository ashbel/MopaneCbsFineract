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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.ArrayList;

import org.apache.fineract.infrastructure.core.service.RoutingDataSource;
import org.apache.fineract.portfolio.loanaccount.domain.LoanTransactionType;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * Periodic accrual ("runaccruals" and the scheduled job) failed for any loan with charges: it records what it accrued
 * as ACCRUAL transactions, but looked up already-accrued charges among FEE transactions, so every run offered the full
 * charge again and the journal's per-charge breakdown no longer matched the fee portion ("Meltdown in advanced
 * accounting", 400).
 */
public class LoanChargeAccrualLookupTest {

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public void chargesForAccrualSubtractWhatPeriodicAccrualAlreadyRecorded() throws Exception {
        final LoanChargeReadPlatformServiceImpl service = new LoanChargeReadPlatformServiceImpl(null, null, mock(RoutingDataSource.class),
                null);
        final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(new ArrayList<>());
        final Field field = LoanChargeReadPlatformServiceImpl.class.getDeclaredField("jdbcTemplate");
        field.setAccessible(true);
        field.set(service, jdbcTemplate);

        service.retrieveLoanChargesForAccural(1L);

        final ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate, org.mockito.Mockito.times(2)).query(anyString(), any(RowMapper.class), args.capture());
        assertEquals("transaction type of the already-accrued lookup", LoanTransactionType.ACCRUAL.getValue(),
                args.getAllValues().get(0)[0]);
    }
}
