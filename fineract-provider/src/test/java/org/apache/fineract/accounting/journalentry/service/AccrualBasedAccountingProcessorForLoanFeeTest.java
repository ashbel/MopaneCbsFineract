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
package org.apache.fineract.accounting.journalentry.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.apache.fineract.accounting.common.AccountingConstants.ACCRUAL_ACCOUNTS_FOR_LOAN;
import org.apache.fineract.accounting.journalentry.data.ChargePaymentDTO;
import org.apache.fineract.accounting.journalentry.data.LoanDTO;
import org.apache.fineract.accounting.journalentry.data.LoanTransactionDTO;
import org.apache.fineract.organisation.office.domain.Office;
import org.apache.fineract.portfolio.loanaccount.data.LoanTransactionEnumData;
import org.junit.Before;
import org.junit.Test;

/**
 * This fork accrues loan charges as "Fees Charged" (type 20) transactions, not ACCRUAL ones. Under upfront accrual
 * accounting they were never journalled: installment fee income was not recognised, and repayments credited a fees
 * receivable that had never been debited.
 */
public class AccrualBasedAccountingProcessorForLoanFeeTest {

    private static final BigDecimal FEES = new BigDecimal("200.00");
    private static final List<ChargePaymentDTO> FEE_PAYMENTS = Collections.singletonList(new ChargePaymentDTO(7L, 2L, FEES));

    private final AccountingProcessorHelper helper = mock(AccountingProcessorHelper.class);
    private final Office office = mock(Office.class);

    @Before
    public void stubOffice() {
        when(this.helper.getOfficeById(anyLong())).thenReturn(this.office);
    }

    @Test
    public void feesChargedTransactionIsJournalledAsAFeeAccrual() {
        process(new LoanTransactionEnumData(20L, "loanTransactionType.fee", "Fees Charged"));

        verify(this.helper).createAccrualBasedJournalEntriesAndReversalsForLoanCharges(eq(this.office), eq("USD"),
                eq(ACCRUAL_ACCOUNTS_FOR_LOAN.FEES_RECEIVABLE.getValue()), eq(ACCRUAL_ACCOUNTS_FOR_LOAN.INCOME_FROM_FEES.getValue()),
                eq(9L), eq(1L), eq("4"), any(Date.class), eq(FEES), eq(false), eq(FEE_PAYMENTS));
    }

    @Test
    public void otherNonCashTransactionsAreStillNotJournalledAsAccruals() {
        process(new LoanTransactionEnumData(19L, "loanTransactionType.incomePosting", "Income Posting"));

        verify(this.helper, never()).createAccrualBasedJournalEntriesAndReversalsForLoanCharges(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any());
    }

    private void process(final LoanTransactionEnumData type) {
        final LoanTransactionDTO transaction = new LoanTransactionDTO(1L, null, "4", new Date(), type, FEES, null, null, FEES, null, null,
                false, FEE_PAYMENTS, Collections.<ChargePaymentDTO>emptyList(), false);
        final LoanDTO loan = new LoanDTO(1L, 9L, 1L, "USD", false, true, false, Collections.singletonList(transaction));

        new AccrualBasedAccountingProcessorForLoan(this.helper).createJournalEntriesForLoan(loan);
    }
}
