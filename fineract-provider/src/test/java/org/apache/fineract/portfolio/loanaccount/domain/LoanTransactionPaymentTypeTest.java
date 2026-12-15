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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;

import org.apache.fineract.organisation.monetary.domain.MonetaryCurrency;
import org.apache.fineract.organisation.monetary.domain.Money;
import org.apache.fineract.organisation.monetary.domain.MoneyHelper;
import org.joda.time.LocalDate;
import org.joda.time.LocalDateTime;
import org.junit.Before;
import org.junit.Test;

/**
 * Interest recalculation replays a loan's payment transactions (isPaymentTransaction) against the schedule. The
 * fork's "Fees Charged" (FEE) transactions record that a charge was applied; replaying them as early payments moved
 * every applied fee into the next installment's principal.
 */
public class LoanTransactionPaymentTypeTest {

    private static final MonetaryCurrency USD = new MonetaryCurrency("USD", 2, null);
    private static final LocalDate DATE = new LocalDate(2026, 11, 30);

    @Before
    public void setUpMoneyRoundingMode() throws Exception {
        final Field field = MoneyHelper.class.getDeclaredField("roundingMode");
        field.setAccessible(true);
        field.set(null, RoundingMode.HALF_EVEN);
    }

    @Test
    public void feesChargedIsNotAPayment() {
        final LoanTransaction fee = LoanTransaction.accrueAtDisbursement(null, Money.of(USD, BigDecimal.valueOf(100)), null, DATE, null,
                LocalDateTime.now(), null);

        assertTrue(fee.isFee());
        assertFalse(fee.isPaymentTransaction());
    }

    @Test
    public void repaymentIsStillAPayment() {
        final LoanTransaction repayment = LoanTransaction.repayment(null, Money.of(USD, BigDecimal.valueOf(100)), null, DATE, null,
                LocalDateTime.now(), null);

        assertTrue(repayment.isPaymentTransaction());
    }
}
