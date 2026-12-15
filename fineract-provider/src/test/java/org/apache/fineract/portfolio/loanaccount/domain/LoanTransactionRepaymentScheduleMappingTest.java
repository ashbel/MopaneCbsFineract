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
package org.apache.fineract.portfolio.loanaccount.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;

import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;

import org.apache.fineract.organisation.monetary.domain.MonetaryCurrency;
import org.apache.fineract.organisation.monetary.domain.Money;
import org.apache.fineract.organisation.monetary.domain.MoneyHelper;
import org.apache.fineract.organisation.office.domain.Office;
import org.joda.time.LocalDate;
import org.joda.time.LocalDateTime;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

/**
 * m_loan_transaction_repayment_schedule_mapping.loan_transaction_id used to be written by a unidirectional
 * {@code @OneToMany @JoinColumn} on {@link LoanTransaction}. EclipseLink then built the mapping row while writing the
 * transaction, before a schedule installment regenerated in the same unit of work (interest recalculation) had its
 * IDENTITY id, and the INSERT bound loan_repayment_schedule_id = NULL. The mapping now owns that column.
 */
public class LoanTransactionRepaymentScheduleMappingTest {

    private final MonetaryCurrency currency = new MonetaryCurrency("USD", 2, null);

    @Before
    public void setUpMoneyRoundingMode() throws Exception {
        Field field = MoneyHelper.class.getDeclaredField("roundingMode");
        field.setAccessible(true);
        field.set(null, RoundingMode.HALF_EVEN);
    }

    @Test
    public void mappingOwnsTheLoanTransactionForeignKey() throws Exception {
        Field back = LoanTransactionToRepaymentScheduleMapping.class.getDeclaredField("loanTransaction");
        assertNotNull(back.getAnnotation(ManyToOne.class));
        assertEquals("loan_transaction_id", back.getAnnotation(JoinColumn.class).name());
        assertFalse(back.getAnnotation(JoinColumn.class).nullable());

        Field collection = LoanTransaction.class.getDeclaredField("loanTransactionToRepaymentScheduleMappings");
        assertEquals("loanTransaction", collection.getAnnotation(OneToMany.class).mappedBy());
        assertTrue("the transaction side must not write the join column too", collection.getAnnotation(JoinColumn.class) == null);
    }

    @Test
    public void addingMappingsSetsTheBackReference() throws Exception {
        LoanTransaction transaction = repayment();
        LoanTransactionToRepaymentScheduleMapping mapping = mapping(newInstallment(new LocalDate(2026, 12, 8)), "2482.76");

        transaction.updateLoanTransactionToRepaymentScheduleMappings(Collections.singletonList(mapping));

        assertEquals(1, transaction.getLoanTransactionToRepaymentScheduleMappings().size());
        assertSame(transaction, owner(mapping));
    }

    @Test
    public void mappingsMovedFromReprocessedCopyPointAtTheKeptTransaction() throws Exception {
        // AbstractLoanRepaymentScheduleTransactionProcessor reprocesses a copy, then hands the copy's mappings to the
        // original transaction when the amounts match. The original is the one that gets persisted.
        LoanTransaction original = repayment();
        LoanTransaction reprocessedCopy = repayment();
        LoanTransactionToRepaymentScheduleMapping mapping = mapping(newInstallment(new LocalDate(2026, 12, 8)), "2482.76");
        reprocessedCopy.updateLoanTransactionToRepaymentScheduleMappings(Collections.singletonList(mapping));

        original.updateLoanTransactionToRepaymentScheduleMappings(reprocessedCopy.getLoanTransactionToRepaymentScheduleMappings());

        assertTrue(original.getLoanTransactionToRepaymentScheduleMappings().contains(mapping));
        assertSame(original, owner(mapping));
    }

    // Read reflectively so this test also compiles, and fails, against the old mapping.
    private static Object owner(LoanTransactionToRepaymentScheduleMapping mapping) throws Exception {
        Field field = LoanTransactionToRepaymentScheduleMapping.class.getDeclaredField("loanTransaction");
        field.setAccessible(true);
        return field.get(mapping);
    }

    private LoanTransaction repayment() {
        return LoanTransaction.repayment(Mockito.mock(Office.class), Money.of(this.currency, new BigDecimal("2528.91")), null,
                new LocalDate(2026, 12, 8), null, new LocalDateTime(), null);
    }

    private LoanTransactionToRepaymentScheduleMapping mapping(LoanRepaymentScheduleInstallment installment, String principal) {
        Money zero = Money.zero(this.currency);
        return LoanTransactionToRepaymentScheduleMapping.createFrom(installment, Money.of(this.currency, new BigDecimal(principal)),
                zero, zero, zero);
    }

    // A regenerated installment: not persisted yet, so no id.
    private LoanRepaymentScheduleInstallment newInstallment(LocalDate dueDate) {
        LoanRepaymentScheduleInstallment installment = Mockito.mock(LoanRepaymentScheduleInstallment.class);
        Mockito.when(installment.getId()).thenReturn(null);
        Mockito.when(installment.getDueDate()).thenReturn(dueDate);
        return installment;
    }
}
