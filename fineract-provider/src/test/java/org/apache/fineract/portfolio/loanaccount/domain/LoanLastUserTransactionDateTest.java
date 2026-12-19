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

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.apache.fineract.organisation.monetary.domain.MonetaryCurrency;
import org.apache.fineract.organisation.monetary.domain.Money;
import org.apache.fineract.organisation.monetary.domain.MoneyHelper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.Before;
import org.junit.Test;

/**
 * With interest recalculation a repayment can't be dated before the loan's last user transaction. The fork's "Fees
 * Charged" (FEE) transactions are posted by the system when a charge is applied (e.g. by the overdue-penalty job), so
 * they must not count: a penalty applied on 9 Dec blocked a repayment for 2 Dec with a 403.
 */
public class LoanLastUserTransactionDateTest {

    private static final MonetaryCurrency USD = new MonetaryCurrency("USD", 2, null);
    private static final LocalDate DISBURSED = LocalDate.of(2026, 11, 25);

    @Before
    public void setUpMoneyRoundingMode() throws Exception {
        final Field field = MoneyHelper.class.getDeclaredField("roundingMode");
        field.setAccessible(true);
        field.set(null, RoundingMode.HALF_EVEN);
    }

    @Test
    public void feesChargedDoesNotMoveTheLastUserTransactionDate() throws Exception {
        final Loan loan = loanDisbursedOn(DISBURSED);
        transactions(loan).add(LoanTransaction.accrueAtDisbursement(null, money(252.89), null, LocalDate.of(2026, 12, 9), null,
                LocalDateTime.now(), null));

        assertEquals(DISBURSED, loan.getLastUserTransactionDate());
    }

    @Test
    public void repaymentStillMovesTheLastUserTransactionDate() throws Exception {
        final Loan loan = loanDisbursedOn(DISBURSED);
        final LocalDate repaid = LocalDate.of(2026, 12, 2);
        transactions(loan).add(LoanTransaction.repayment(null, money(100), null, repaid, null, LocalDateTime.now(), null));

        assertEquals(repaid, loan.getLastUserTransactionDate());
    }

    private static Loan loanDisbursedOn(final LocalDate date) throws Exception {
        final java.lang.reflect.Constructor<Loan> constructor = Loan.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        final Loan loan = constructor.newInstance();
        loan.setActualDisbursementDate(org.apache.fineract.infrastructure.core.service.DateUtils.toDateAtStartOfDay(date));
        return loan;
    }

    @SuppressWarnings("unchecked")
    private static List<LoanTransaction> transactions(final Loan loan) throws Exception {
        final Field field = Loan.class.getDeclaredField("loanTransactions");
        field.setAccessible(true);
        return (List<LoanTransaction>) field.get(loan);
    }

    private static Money money(final double amount) {
        return Money.of(USD, BigDecimal.valueOf(amount));
    }
}
