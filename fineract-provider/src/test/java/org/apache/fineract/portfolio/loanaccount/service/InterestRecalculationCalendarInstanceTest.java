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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.fineract.portfolio.calendar.domain.CalendarEntityType;
import org.apache.fineract.portfolio.calendar.domain.CalendarInstance;
import org.apache.fineract.portfolio.calendar.domain.CalendarInstanceRepository;
import org.apache.fineract.portfolio.loanaccount.domain.Loan;
import org.apache.fineract.portfolio.loanaccount.domain.LoanInterestRecalculationDetails;
import org.apache.fineract.portfolio.loanaccount.domain.LoanRepositoryWrapper;
import org.apache.fineract.portfolio.loanproduct.domain.InterestRecalculationCompoundingMethod;
import org.apache.fineract.portfolio.loanproduct.domain.RecalculationFrequencyType;
import org.joda.time.LocalDate;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mockito;

/**
 * EclipseLink assigns IDENTITY ids only on flush. The interest-recalculation calendar instance is keyed on the
 * recalculation details' id, so without a flush first it was inserted with entity_id NULL and loan submission
 * failed with "Column 'entity_id' cannot be null".
 */
public class InterestRecalculationCalendarInstanceTest {

    private static final Long DETAILS_ID = 42L;

    private LoanApplicationWritePlatformServiceJpaRepositoryImpl service;
    private LoanRepositoryWrapper loanRepositoryWrapper;
    private CalendarInstanceRepository calendarInstanceRepository;
    private Loan loan;
    private LoanInterestRecalculationDetails details;
    private final AtomicBoolean flushed = new AtomicBoolean(false);

    @Before
    public void setUp() throws Exception {
        this.service = mock(LoanApplicationWritePlatformServiceJpaRepositoryImpl.class, Mockito.CALLS_REAL_METHODS);
        this.loanRepositoryWrapper = mock(LoanRepositoryWrapper.class);
        this.calendarInstanceRepository = mock(CalendarInstanceRepository.class);
        setField("loanRepositoryWrapper", this.loanRepositoryWrapper);
        setField("calendarInstanceRepository", this.calendarInstanceRepository);

        this.loan = mock(Loan.class);
        this.details = mock(LoanInterestRecalculationDetails.class);
        when(this.loan.loanInterestRecalculationDetails()).thenReturn(this.details);
        when(this.loan.getExpectedDisbursedOnLocalDate()).thenReturn(new LocalDate(2026, 1, 15));
        when(this.details.getRestFrequencyType()).thenReturn(RecalculationFrequencyType.DAILY);
        when(this.details.getRestInterval()).thenReturn(1);
        when(this.details.getInterestRecalculationCompoundingMethod()).thenReturn(InterestRecalculationCompoundingMethod.NONE);
        // Like EclipseLink with IDENTITY: the id exists only once the loan has been flushed.
        when(this.details.getId()).thenAnswer(invocation -> this.flushed.get() ? DETAILS_ID : null);
        when(this.loanRepositoryWrapper.saveAndFlush(this.loan)).thenAnswer(invocation -> {
            this.flushed.set(true);
            return this.loan;
        });
    }

    @Test
    public void flushesBeforeKeyingCalendarInstanceOnUnflushedDetails() throws Exception {
        createCalendarInstance();

        InOrder order = Mockito.inOrder(this.loanRepositoryWrapper, this.calendarInstanceRepository);
        order.verify(this.loanRepositoryWrapper).saveAndFlush(this.loan);
        ArgumentCaptor<CalendarInstance> saved = ArgumentCaptor.forClass(CalendarInstance.class);
        order.verify(this.calendarInstanceRepository).save(saved.capture());

        assertEquals(DETAILS_ID, saved.getValue().getEntityId());
        assertEquals(CalendarEntityType.LOAN_RECALCULATION_REST_DETAIL.getValue(), saved.getValue().getEntityTypeId());
    }

    @Test
    public void doesNotFlushAgainWhenDetailsAlreadyHaveAnId() throws Exception {
        this.flushed.set(true);

        createCalendarInstance();

        verify(this.loanRepositoryWrapper, never()).saveAndFlush(any(Loan.class));
        ArgumentCaptor<CalendarInstance> saved = ArgumentCaptor.forClass(CalendarInstance.class);
        verify(this.calendarInstanceRepository).save(saved.capture());
        assertEquals(DETAILS_ID, saved.getValue().getEntityId());
    }

    private void createCalendarInstance() throws Exception {
        Method method = LoanApplicationWritePlatformServiceJpaRepositoryImpl.class
                .getDeclaredMethod("createAndPersistCalendarInstanceForInterestRecalculation", Loan.class);
        method.setAccessible(true);
        method.invoke(this.service, this.loan);
    }

    private void setField(String name, Object value) throws Exception {
        Field field = LoanApplicationWritePlatformServiceJpaRepositoryImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(this.service, value);
    }
}
