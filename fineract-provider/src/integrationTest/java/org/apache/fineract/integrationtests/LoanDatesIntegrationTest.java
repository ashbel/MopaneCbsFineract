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
package org.apache.fineract.integrationtests;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.LoanRescheduleRequestHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.loans.LoanTransactionHelper;
import org.apache.fineract.integrationtests.loanaccount.guarantor.GuarantorHelper;
import org.apache.fineract.integrationtests.loanaccount.guarantor.GuarantorTestBuilder;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * The dates the loan read side shows: a loan's timeline as it is submitted, approved, disbursed, repaid and closed;
 * its repayment schedule (monthly due dates clamped to the month end, weekly ones, first repayment on a set date) and
 * transactions; when it fell into arrears; the dates and amounts of the loan, repayment, prepayment, foreclosure,
 * interest waiver, write-off, close and disbursement templates; the due dates of its charges; funds a guarantor holds
 * for it; a reschedule request and the schedule it leaves; and the tranches of a multi-disbursement loan. Dates are
 * counted from the tenant's today.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class LoanDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH);

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private LocalDate today;
    private Integer clientId;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        this.clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2020");
    }

    @Test
    public void showsTheTimelineAtEachStageOfALoan() {
        final LocalDate disbursedOn = this.today.withDayOfMonth(10).minusMonths(4);
        final Integer loanId = apply(flatProduct(dates()), disbursedOn.minusDays(10), disbursedOn, dates());

        Map timeline = timeline(loanId);
        assertEquals("loanStatusType.submitted.and.pending.approval", status(loanId));
        assertEquals(date(disbursedOn.minusDays(10)), timeline.get("submittedOnDate"));
        assertEquals(date(disbursedOn), timeline.get("expectedDisbursementDate"));
        assertEquals(date(disbursedOn.plusMonths(3)), timeline.get("expectedMaturityDate"));
        assertNull(timeline.get("approvedOnDate"));
        assertNull(timeline.get("actualDisbursementDate"));

        approve(loanId, disbursedOn.minusDays(5));
        timeline = timeline(loanId);
        assertEquals(date(disbursedOn.minusDays(5)), timeline.get("approvedOnDate"));
        assertEquals("mifos", timeline.get("approvedByUsername"));
        assertNull(timeline.get("actualDisbursementDate"));

        disburse(loanId, disbursedOn);
        timeline = timeline(loanId);
        assertEquals(date(disbursedOn), timeline.get("actualDisbursementDate"));
        assertEquals("mifos", timeline.get("disbursedByUsername"));
        assertNull(timeline.get("closedOnDate"));

        repay(loanId, this.today.minusDays(20), "1030");
        repay(loanId, this.today.minusDays(5), "2060");
        timeline = timeline(loanId);
        assertEquals("loanStatusType.closed.obligations.met", status(loanId));
        assertEquals(date(disbursedOn.minusDays(10)), timeline.get("submittedOnDate"));
        assertEquals(date(disbursedOn.minusDays(5)), timeline.get("approvedOnDate"));
        assertEquals(date(disbursedOn), timeline.get("expectedDisbursementDate"));
        assertEquals(date(disbursedOn), timeline.get("actualDisbursementDate"));
        assertEquals(date(this.today.minusDays(5)), timeline.get("closedOnDate"));
        assertEquals(date(disbursedOn.plusMonths(3)), timeline.get("expectedMaturityDate"));
        // closing a loan does not fill in its actual maturity date
        assertNull(timeline.get("actualMaturityDate"));
    }

    @Test
    public void showsWhenEachInstallmentWasMetAndEachTransactionsDates() {
        final LocalDate disbursedOn = this.today.withDayOfMonth(10).minusMonths(4);
        final Integer loanId = activeLoan(flatProduct(dates()), disbursedOn);
        repay(loanId, this.today.minusDays(20), "1030");
        repay(loanId, this.today.minusDays(5), "2060");

        final Map loan = get("loans/" + loanId + "?associations=repaymentSchedule,transactions");
        final Map schedule = (Map) loan.get("repaymentSchedule");
        assertEquals((int) ChronoUnit.DAYS.between(disbursedOn, disbursedOn.plusMonths(3)), schedule.get("loanTermInDays"));
        assertEquals(3090.0, amount(schedule.get("totalRepayment")), 0.001);
        assertEquals(3090.0, amount(schedule.get("totalPaidLate")), 0.001);
        assertEquals(0.0, amount(schedule.get("totalOutstanding")), 0.001);

        final List<Map> periods = (List<Map>) schedule.get("periods");
        assertEquals(4, periods.size());
        assertNull(periods.get(0).get("fromDate"));
        assertEquals(date(disbursedOn), periods.get(0).get("dueDate"));
        final LocalDate[] metOn = { this.today.minusDays(20), this.today.minusDays(5), this.today.minusDays(5) };
        for (int i = 1; i <= 3; i++) {
            final Map period = periods.get(i);
            assertEquals(date(disbursedOn.plusMonths(i - 1)), period.get("fromDate"));
            assertEquals(date(disbursedOn.plusMonths(i)), period.get("dueDate"));
            assertEquals(date(metOn[i - 1]), period.get("obligationsMetOnDate"));
            assertEquals(true, period.get("complete"));
            assertEquals((int) ChronoUnit.DAYS.between(disbursedOn.plusMonths(i - 1), disbursedOn.plusMonths(i)), period.get("daysInPeriod"));
            assertEquals(1030.0, amount(period.get("totalPaidLateForPeriod")), 0.001);
        }

        final List<Map> transactions = (List<Map>) loan.get("transactions");
        assertEquals(4, transactions.size());
        // the interest of a flat loan is booked on the day it is disbursed; the two come in either order
        final boolean disbursementFirst = "loanTransactionType.disbursement".equals(type(transactions.get(0)));
        assertTransaction(transactions.get(disbursementFirst ? 0 : 1), "loanTransactionType.disbursement", disbursedOn, 3000.0);
        assertTransaction(transactions.get(disbursementFirst ? 1 : 0), "loanTransactionType.accrual", disbursedOn, 90.0);
        assertTransaction(transactions.get(2), "loanTransactionType.repayment", this.today.minusDays(20), 1030.0);
        assertTransaction(transactions.get(3), "loanTransactionType.repayment", this.today.minusDays(5), 2060.0);
        assertEquals(1000.0, amount(transactions.get(2).get("principalPortion")), 0.001);
        assertEquals(30.0, amount(transactions.get(2).get("interestPortion")), 0.001);
    }

    @Test
    public void clampsMonthlyDueDatesToTheMonthEnd() {
        final Integer productId = flatProduct(dates("numberOfRepayments", 4));
        final LocalDate disbursedOn = LocalDate.of(this.today.getYear() - 1, 12, 31);
        final Integer loanId = apply(productId, disbursedOn, disbursedOn, dates("loanTermFrequency", 4, "numberOfRepayments", 4));
        approve(loanId, disbursedOn);
        disburse(loanId, disbursedOn);

        // each due date is counted from the disbursement date, so March is back on the 31st after February
        Map loan = get("loans/" + loanId + "?associations=repaymentSchedule");
        assertMonthlyPeriods(loan, disbursedOn, disbursedOn);
        assertEquals(date(disbursedOn.plusMonths(4)), ((Map) loan.get("timeline")).get("expectedMaturityDate"));
        Map schedule = (Map) loan.get("repaymentSchedule");
        assertEquals((int) ChronoUnit.DAYS.between(disbursedOn, disbursedOn.plusMonths(4)), schedule.get("loanTermInDays"));
        assertEquals(120.0, amount(schedule.get("totalInterestCharged")), 0.001);
        assertEquals(3120.0, amount(schedule.get("totalRepaymentExpected")), 0.001);

        // a first repayment on the 31st after a longer first period
        final LocalDate submittedOn = LocalDate.of(this.today.getYear() - 1, 12, 15);
        final LocalDate firstRepaymentOn = LocalDate.of(this.today.getYear(), 1, 31);
        final Integer laterStart = apply(productId, submittedOn, submittedOn, dates("loanTermFrequency", 4, "numberOfRepayments", 4,
                "repaymentsStartingFromDate", FORMAT.format(firstRepaymentOn)));
        loan = get("loans/" + laterStart + "?associations=repaymentSchedule");
        assertMonthlyPeriods(loan, submittedOn, disbursedOn);
        final List<Map> periods = (List<Map>) ((Map) loan.get("repaymentSchedule")).get("periods");
        assertEquals((int) ChronoUnit.DAYS.between(submittedOn, firstRepaymentOn), periods.get(1).get("daysInPeriod"));
        assertEquals(30.0, amount(periods.get(1).get("interestOriginalDue")), 0.001);
        schedule = (Map) loan.get("repaymentSchedule");
        assertEquals((int) ChronoUnit.DAYS.between(submittedOn, disbursedOn.plusMonths(4)), schedule.get("loanTermInDays"));
        assertEquals(date(disbursedOn.plusMonths(4)), ((Map) loan.get("timeline")).get("expectedMaturityDate"));
    }

    @Test
    public void spacesWeeklyDueDatesSevenDaysApart() {
        LocalDate disbursedOn = this.today.minusMonths(2).withDayOfMonth(2);
        if (disbursedOn.getMonthValue() == 2) {
            disbursedOn = disbursedOn.minusMonths(1);
        }
        final Integer productId = flatProduct(dates("numberOfRepayments", 4, "repaymentFrequencyType", 1));
        final Integer loanId = activeLoan(productId, disbursedOn, dates("loanTermFrequency", 4, "loanTermFrequencyType", 1,
                "numberOfRepayments", 4, "repaymentFrequencyType", 1));

        final Map loan = get("loans/" + loanId + "?associations=repaymentSchedule");
        final Map schedule = (Map) loan.get("repaymentSchedule");
        assertEquals(28, schedule.get("loanTermInDays"));
        // 1% a month is 12/52 % a week
        assertEquals(27.69, amount(schedule.get("totalInterestCharged")), 0.001);
        assertEquals(3027.69, amount(schedule.get("totalRepaymentExpected")), 0.001);
        assertEquals(date(disbursedOn.plusWeeks(4)), ((Map) loan.get("timeline")).get("expectedMaturityDate"));
        final List<Map> periods = (List<Map>) schedule.get("periods");
        assertEquals(5, periods.size());
        final double[] interest = { 6.92, 6.92, 6.92, 6.93 };
        for (int i = 1; i <= 4; i++) {
            final Map period = periods.get(i);
            assertEquals(i, period.get("period"));
            assertEquals(date(disbursedOn.plusWeeks(i - 1)), period.get("fromDate"));
            assertEquals(date(disbursedOn.plusWeeks(i)), period.get("dueDate"));
            assertEquals(7, period.get("daysInPeriod"));
            assertEquals(interest[i - 1], amount(period.get("interestOriginalDue")), 0.001);
        }
    }

    @Test
    public void showsSinceWhenALoanIsOverdue() {
        final LocalDate disbursedOn = pastDay(75);
        final Integer loanId = activeLoan(flatProduct(dates()), disbursedOn);

        Map loan = get("loans/" + loanId);
        Map summary = (Map) loan.get("summary");
        assertEquals(true, loan.get("inArrears"));
        // a loan is only marked a non-performing asset by the scheduler job
        assertEquals(false, loan.get("isNPA"));
        assertEquals(date(disbursedOn.plusMonths(1)), summary.get("overdueSinceDate"));
        assertEquals(2060.0, amount(summary.get("totalOverdue")), 0.001);
        assertEquals(2000.0, amount(summary.get("principalOverdue")), 0.001);

        repay(loanId, this.today, "1030");
        loan = get("loans/" + loanId);
        summary = (Map) loan.get("summary");
        assertEquals(true, loan.get("inArrears"));
        assertEquals(date(disbursedOn.plusMonths(2)), summary.get("overdueSinceDate"));
        assertEquals(1030.0, amount(summary.get("totalOverdue")), 0.001);

        repay(loanId, this.today, "1030");
        loan = get("loans/" + loanId);
        summary = (Map) loan.get("summary");
        assertEquals(false, loan.get("inArrears"));
        assertNull(summary.get("overdueSinceDate"));
        assertEquals(0.0, amount(summary.get("totalOverdue")), 0.001);
    }

    @Test
    public void offersTodayAsTheExpectedDisbursementDateOfANewLoan() {
        Map template = get("loans/template?templateType=individual&clientId=" + this.clientId);
        assertEquals(date(this.today), ((Map) template.get("timeline")).get("expectedDisbursementDate"));

        template = get("loans/template?templateType=individual&clientId=" + this.clientId + "&productId=" + flatProduct(dates()));
        assertEquals(date(this.today), ((Map) template.get("timeline")).get("expectedDisbursementDate"));
    }

    @Test
    public void offersTheNextInstallmentInTheRepaymentTemplate() {
        final LocalDate disbursedOn = pastDay(75);
        final Integer loanId = activeLoan(flatProduct(dates()), disbursedOn);

        Map template = template(loanId, "repayment");
        assertEquals("loanTransactionType.repayment", type(template));
        assertEquals(date(disbursedOn.plusMonths(1)), template.get("date"));
        assertEquals(1030.0, amount(template.get("amount")), 0.001);
        assertEquals(1000.0, amount(template.get("principalPortion")), 0.001);
        assertEquals(30.0, amount(template.get("interestPortion")), 0.001);

        // once paid after the next installment fell due, the template offers the day of the last payment
        repay(loanId, this.today.minusDays(3), "1030");
        template = template(loanId, "repayment");
        assertEquals(date(this.today.minusDays(3)), template.get("date"));
        assertEquals(1030.0, amount(template.get("amount")), 0.001);

        repay(loanId, this.today.minusDays(2), "1030");
        template = template(loanId, "repayment");
        assertEquals(date(disbursedOn.plusMonths(3)), template.get("date"));
        assertEquals(1030.0, amount(template.get("amount")), 0.001);
    }

    @Test
    public void datesPrepaymentAndForeclosureTemplatesTodayWhateverDateIsAsked() {
        final LocalDate disbursedOn = pastDay(75);
        final Integer loanId = activeLoan(flatProduct(dates()), disbursedOn);
        final LocalDate threeDaysAgo = this.today.minusDays(3);

        Map template = template(loanId, "prepayLoan");
        assertEquals(date(this.today), template.get("date"));
        assertEquals(3090.0, amount(template.get("amount")), 0.001);
        template = template(loanId, "prepayLoan", threeDaysAgo);
        assertEquals(date(this.today), template.get("date"));
        assertEquals(3090.0, amount(template.get("amount")), 0.001);
        assertEquals(3000.0, amount(template.get("outstandingLoanBalance")), 0.001);

        // the installments due so far in full, and the current one's interest up to the date asked for
        template = template(loanId, "foreclosure");
        assertEquals("loanTransactionType.repayment", type(template));
        assertEquals(date(this.today), template.get("date"));
        assertEquals(3000.0, amount(template.get("principalPortion")), 0.001);
        assertEquals(foreclosureInterest(disbursedOn, this.today), amount(template.get("interestPortion")), 0.001);
        assertEquals(3000.0 + foreclosureInterest(disbursedOn, this.today), amount(template.get("amount")), 0.001);

        template = template(loanId, "foreclosure", threeDaysAgo);
        assertEquals(date(this.today), template.get("date"));
        assertEquals(foreclosureInterest(disbursedOn, threeDaysAgo), amount(template.get("interestPortion")), 0.001);
        assertEquals(3000.0 + foreclosureInterest(disbursedOn, threeDaysAgo), amount(template.get("amount")), 0.001);
    }

    @Test
    public void datesTheWaiverWriteOffCloseAndDisbursementTemplates() {
        final LocalDate disbursedOn = pastDay(75);
        final Integer productId = flatProduct(dates());
        final Integer loanId = activeLoan(productId, disbursedOn);

        Map template = template(loanId, "waiveinterest");
        assertEquals("loanTransactionType.waiver", type(template));
        assertEquals(date(disbursedOn.plusMonths(1)), template.get("date"));
        assertEquals(30.0, amount(template.get("amount")), 0.001);

        // the principal outstanding and the interest of the installments due so far
        template = template(loanId, "writeoff");
        assertEquals("loanTransactionType.writeOff", type(template));
        assertEquals(date(this.today), template.get("date"));
        assertEquals(3060.0, amount(template.get("amount")), 0.001);

        for (final String command : Arrays.asList("close-rescheduled", "close")) {
            template = template(loanId, command);
            assertEquals("loanTransactionType.writeOff", type(template));
            assertEquals(date(this.today), template.get("date"));
            assertNull(template.get("amount"));
        }

        template = template(loanId, "refundbycash");
        assertEquals("loanTransactionType.refund", type(template));
        assertEquals(date(this.today), template.get("date"));

        template = template(loanId, "disburse");
        assertEquals("loanTransactionType.disbursement", type(template));
        assertEquals(date(disbursedOn), template.get("date"));
        assertEquals(3000.0, amount(template.get("amount")), 0.001);
        assertEquals(date(this.today), template.get("possibleNextRepaymentDate"));

        final LocalDate expectedOn = this.today.plusDays(10);
        final Integer approvedLoan = apply(productId, this.today.minusDays(2), expectedOn, dates());
        approve(approvedLoan, this.today.minusDays(1));
        template = template(approvedLoan, "disburse");
        assertEquals(date(expectedOn), template.get("date"));
        assertEquals(3000.0, amount(template.get("amount")), 0.001);
        assertEquals(date(this.today), template.get("possibleNextRepaymentDate"));
    }

    @Test
    public void showsTheDueDatesOfALoansCharges() {
        final Integer specifiedDueDate = charge(2, "50");
        final Integer installmentFee = charge(8, "10");
        final LocalDate disbursedOn = pastDay(75);
        final List<Map> charges = new ArrayList<>();
        charges.add(values("chargeId", specifiedDueDate, "amount", "50", "dueDate", FORMAT.format(disbursedOn.plusDays(20))));
        charges.add(values("chargeId", installmentFee, "amount", "10"));
        final Integer loanId = activeLoan(flatProduct(dates()), disbursedOn, dates("charges", charges));
        final Integer addedLater = new LoanTransactionHelper(this.requestSpec, this.ok).addChargesForLoan(loanId,
                json(dates("chargeId", specifiedDueDate, "amount", "25", "dueDate", FORMAT.format(this.today.minusDays(2)))));

        Integer installmentFeeId = null;
        for (final Map loanCharge : list("loans/" + loanId + "/charges")) {
            if (installmentFee.equals(loanCharge.get("chargeId"))) {
                installmentFeeId = (Integer) loanCharge.get("id");
                // an installment fee has no due date of its own
                assertNull(loanCharge.get("dueDate"));
                assertEquals(30.0, amount(loanCharge.get("amount")), 0.001);
            } else if (addedLater.equals(loanCharge.get("id"))) {
                assertEquals(date(this.today.minusDays(2)), loanCharge.get("dueDate"));
            } else {
                assertEquals(date(disbursedOn.plusDays(20)), loanCharge.get("dueDate"));
                assertEquals(50.0, amount(loanCharge.get("amount")), 0.001);
            }
        }

        final List<Map> installments = (List<Map>) get("loans/" + loanId + "/charges/" + installmentFeeId).get("installmentChargeData");
        assertEquals(3, installments.size());
        for (int i = 0; i < 3; i++) {
            assertEquals(i + 1, installments.get(i).get("installmentNumber"));
            assertEquals(date(disbursedOn.plusMonths(i + 1)), installments.get(i).get("dueDate"));
            assertEquals(10.0, amount(installments.get(i).get("amount")), 0.001);
        }
        assertEquals(date(this.today.minusDays(2)), get("loans/" + loanId + "/charges/" + addedLater).get("dueDate"));

        // each charge falls in the installment its due date is in
        final List<Map> periods = (List<Map>) ((Map) get("loans/" + loanId + "?associations=repaymentSchedule").get("repaymentSchedule"))
                .get("periods");
        assertEquals(60.0, amount(periods.get(1).get("feeChargesDue")), 0.001);
        assertEquals(10.0, amount(periods.get(2).get("feeChargesDue")), 0.001);
        assertEquals(35.0, amount(periods.get(3).get("feeChargesDue")), 0.001);
    }

    @Test
    public void showsTheDatesOfFundsAGuarantorHolds() {
        final Integer guarantorClient = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2020");
        final Integer savingsId = savingsAccount(guarantorClient, this.today.minusDays(60), "5000");
        final LocalDate disbursedOn = pastDay(40);
        final Integer loanId = apply(flatProduct(dates("holdGuaranteeFunds", true, "mandatoryGuarantee", 10,
                "minimumGuaranteeFromOwnFunds", 0, "minimumGuaranteeFromGuarantor", 10)), disbursedOn.minusDays(5), disbursedOn, dates());
        final GuarantorHelper guarantors = new GuarantorHelper(this.requestSpec, this.ok);
        guarantors.createGuarantor(loanId, new GuarantorTestBuilder()
                .existingCustomerWithGuaranteeAmount(guarantorClient.toString(), savingsId.toString(), "1000").build());
        final Map external = dates("guarantorTypeId", 3, "firstname", "External", "lastname", "Guarantor", "addressLine1", "Main Street",
                "city", "Pune", "dob", FORMAT.format(LocalDate.of(1980, 2, 29)));
        guarantors.createGuarantor(loanId, json(external));
        approve(loanId, disbursedOn.minusDays(2));

        Map customer = guarantor(loanId, "guarantor.existing.customer");
        assertEquals(date(LocalDate.of(2020, 1, 1)), customer.get("joinedDate"));
        Map funding = (Map) ((List) customer.get("guarantorFundingDetails")).get(0);
        assertEquals("guarantorFundStatusType.active", ((Map) funding.get("status")).get("code"));
        List<Map> held = (List<Map>) funding.get("guarantorTransactions");
        assertEquals(1, held.size());
        Map hold = (Map) held.get(0).get("onHoldTransactionData");
        assertEquals(date(disbursedOn.minusDays(2)), hold.get("transactionDate"));
        assertEquals(1000.0, amount(hold.get("amount")), 0.001);
        assertEquals(date(LocalDate.of(1980, 2, 29)), guarantor(loanId, "guarantor.external").get("dob"));

        disburse(loanId, disbursedOn);
        repay(loanId, this.today.minusDays(3), "3090");
        final List<Map> onHold = (List<Map>) get("savingsaccounts/" + savingsId + "/onholdtransactions").get("pageItems");
        assertEquals(2, onHold.size());
        assertEquals(date(disbursedOn.minusDays(2)), onHold.get(0).get("transactionDate"));
        assertEquals("deposutAccountOnHoldTransactionType.release", ((Map) onHold.get(1).get("transactionType")).get("code"));
        assertEquals(date(this.today.minusDays(3)), onHold.get(1).get("transactionDate"));

        // the guarantor shows the funds released, but lists only the hold
        customer = guarantor(loanId, "guarantor.existing.customer");
        funding = (Map) ((List) customer.get("guarantorFundingDetails")).get(0);
        assertEquals("guarantorFundStatusType.completed", ((Map) funding.get("status")).get("code"));
        assertEquals(1000.0, amount(funding.get("amountReleased")), 0.001);
        held = (List<Map>) funding.get("guarantorTransactions");
        assertEquals(1, held.size());
        assertEquals(date(disbursedOn.minusDays(2)), ((Map) held.get(0).get("onHoldTransactionData")).get("transactionDate"));
    }

    @Test
    public void showsARescheduleRequestAndTheScheduleItLeaves() {
        final LocalDate disbursedOn = pastDay(40);
        final Integer loanId = activeLoan(flatProduct(dates()), disbursedOn);
        final LocalDate from = disbursedOn.plusMonths(2);
        final LocalDate adjusted = from.plusDays(10);
        final LoanRescheduleRequestHelper reschedules = new LoanRescheduleRequestHelper(this.requestSpec, this.ok);
        final Integer requestId = reschedules.createLoanRescheduleRequest(json(dates("loanId", loanId, "rescheduleFromDate",
                FORMAT.format(from), "adjustedDueDate", FORMAT.format(adjusted), "submittedOnDate", FORMAT.format(this.today.minusDays(1)),
                "rescheduleReasonId", 1)));

        Map request = get("rescheduleloans/" + requestId);
        assertEquals(loanId, request.get("loanId"));
        assertEquals(date(from), request.get("rescheduleFromDate"));
        assertEquals(2, request.get("rescheduleFromInstallment"));
        assertEquals(date(this.today.minusDays(1)), ((Map) request.get("timeline")).get("submittedOnDate"));
        assertNull(((Map) request.get("timeline")).get("approvedOnDate"));
        final Map variation = (Map) ((List) request.get("loanTermVariationsData")).get(0);
        assertEquals("loanTermType.dueDate", ((Map) variation.get("termType")).get("code"));
        assertEquals(date(from), variation.get("termVariationApplicableFrom"));
        assertEquals(date(adjusted), variation.get("dateValue"));

        reschedules.approveLoanRescheduleRequest(requestId, json(dates("approvedOnDate", FORMAT.format(this.today))));
        request = get("rescheduleloans/" + requestId);
        assertEquals("loanStatusType.approved", ((Map) request.get("statusEnum")).get("code"));
        assertEquals(date(this.today.minusDays(1)), ((Map) request.get("timeline")).get("submittedOnDate"));
        assertEquals(date(this.today), ((Map) request.get("timeline")).get("approvedOnDate"));

        // the installments after the moved one follow it a month apart
        final Map loan = get("loans/" + loanId + "?associations=repaymentSchedule");
        final List<Map> periods = (List<Map>) ((Map) loan.get("repaymentSchedule")).get("periods");
        assertPeriod(periods.get(1), disbursedOn, disbursedOn.plusMonths(1));
        assertPeriod(periods.get(2), disbursedOn.plusMonths(1), adjusted);
        assertPeriod(periods.get(3), adjusted, adjusted.plusMonths(1));
        assertEquals(30.0, amount(periods.get(2).get("interestDue")), 0.001);
        assertEquals((int) ChronoUnit.DAYS.between(disbursedOn, adjusted.plusMonths(1)),
                ((Map) loan.get("repaymentSchedule")).get("loanTermInDays"));
        assertEquals(date(adjusted.plusMonths(1)), ((Map) loan.get("timeline")).get("expectedMaturityDate"));
        assertEquals(date(disbursedOn), ((Map) loan.get("timeline")).get("actualDisbursementDate"));
    }

    @Test
    public void showsTheExpectedAndActualDateOfEachTranche() {
        final LocalDate disbursedOn = pastDay(40);
        final LocalDate secondTranche = disbursedOn.plusDays(14);
        final Integer productId = flatProduct(dates("multiDisburseLoan", true, "maxTrancheCount", 3, "outstandingLoanBalance", 35000,
                "interestType", 0, "interestCalculationPeriodType", 0));
        final List<Map> tranches = new ArrayList<>();
        tranches.add(dates("expectedDisbursementDate", FORMAT.format(disbursedOn), "principal", 2000));
        tranches.add(dates("expectedDisbursementDate", FORMAT.format(secondTranche), "principal", 1000));
        final Integer loanId = apply(productId, disbursedOn, disbursedOn, dates("interestType", 0, "interestCalculationPeriodType", 0,
                "maxOutstandingLoanBalance", 35000, "disbursementData", tranches));

        List<Map> details = disbursementDetails(loanId);
        assertEquals(2, details.size());
        assertEquals(date(disbursedOn), details.get(0).get("expectedDisbursementDate"));
        assertNull(details.get(0).get("actualDisbursementDate"));
        assertEquals(date(secondTranche), details.get(1).get("expectedDisbursementDate"));

        approve(loanId, disbursedOn);
        Utils.performServerPost(this.requestSpec, this.ok, url("loans/" + loanId + "?command=disburse"),
                json(dates("actualDisbursementDate", FORMAT.format(disbursedOn), "transactionAmount", "2000")), "loanId");
        details = disbursementDetails(loanId);
        assertEquals(date(disbursedOn), details.get(0).get("actualDisbursementDate"));
        assertNull(details.get(1).get("actualDisbursementDate"));

        // the next tranche, and the first installment due on or after it
        final Map template = template(loanId, "disburse");
        assertEquals(date(secondTranche), template.get("date"));
        assertEquals(1000.0, amount(template.get("amount")), 0.001);
        assertEquals(date(disbursedOn.plusMonths(1)), template.get("possibleNextRepaymentDate"));

        Utils.performServerPost(this.requestSpec, this.ok, url("loans/" + loanId + "?command=disburse"),
                json(dates("actualDisbursementDate", FORMAT.format(secondTranche.plusDays(2)), "transactionAmount", "1000")), "loanId");
        final Map loan = get("loans/" + loanId + "?associations=repaymentSchedule,transactions,multiDisburseDetails");
        details = (List<Map>) loan.get("disbursementDetails");
        assertEquals(date(secondTranche), details.get(1).get("expectedDisbursementDate"));
        assertEquals(date(secondTranche.plusDays(2)), details.get(1).get("actualDisbursementDate"));
        final Map timeline = (Map) loan.get("timeline");
        assertEquals(date(disbursedOn), timeline.get("expectedDisbursementDate"));
        assertEquals(date(disbursedOn), timeline.get("actualDisbursementDate"));
        assertEquals(date(disbursedOn.plusMonths(3)), timeline.get("expectedMaturityDate"));

        final List<Map> periods = (List<Map>) ((Map) loan.get("repaymentSchedule")).get("periods");
        assertEquals(5, periods.size());
        assertEquals(date(disbursedOn), periods.get(0).get("dueDate"));
        assertEquals(2000.0, amount(periods.get(0).get("principalDisbursed")), 0.001);
        assertEquals(date(secondTranche.plusDays(2)), periods.get(1).get("dueDate"));
        assertEquals(1000.0, amount(periods.get(1).get("principalDisbursed")), 0.001);
        for (int i = 1; i <= 3; i++) {
            assertPeriod(periods.get(i + 1), disbursedOn.plusMonths(i - 1), disbursedOn.plusMonths(i));
        }

        final List<Map> disbursements = new ArrayList<>();
        for (final Map transaction : (List<Map>) loan.get("transactions")) {
            if ("loanTransactionType.disbursement".equals(type(transaction))) {
                disbursements.add(transaction);
            }
        }
        assertEquals(2, disbursements.size());
        assertTransaction(disbursements.get(0), "loanTransactionType.disbursement", disbursedOn, 2000.0);
        assertTransaction(disbursements.get(1), "loanTransactionType.disbursement", secondTranche.plusDays(2), 1000.0);
    }

    /** The interest a foreclosure on the given day asks for: two installments in full and part of the third. */
    private static double foreclosureInterest(final LocalDate disbursedOn, final LocalDate on) {
        final LocalDate periodStart = disbursedOn.plusMonths(2);
        final long elapsed = ChronoUnit.DAYS.between(periodStart, on);
        final long length = ChronoUnit.DAYS.between(periodStart, disbursedOn.plusMonths(3));
        return BigDecimal.valueOf(30 * elapsed).divide(BigDecimal.valueOf(length), 2, RoundingMode.HALF_EVEN).add(BigDecimal.valueOf(60))
                .doubleValue();
    }

    /** A past day this many days ago or a little earlier, on neither the first of a month nor after the 28th. */
    private LocalDate pastDay(final int daysAgo) {
        LocalDate day = this.today.minusDays(daysAgo);
        while (day.getDayOfMonth() > 28 || day.getDayOfMonth() == 1) {
            day = day.minusDays(1);
        }
        return day;
    }

    private void assertMonthlyPeriods(final Map loan, final LocalDate firstFrom, final LocalDate monthEnd) {
        final List<Map> periods = (List<Map>) ((Map) loan.get("repaymentSchedule")).get("periods");
        assertEquals(5, periods.size());
        assertEquals(date(firstFrom), periods.get(0).get("dueDate"));
        LocalDate from = firstFrom;
        for (int i = 1; i <= 4; i++) {
            final LocalDate due = monthEnd.plusMonths(i);
            assertEquals(due.lengthOfMonth(), due.getDayOfMonth());
            assertPeriod(periods.get(i), from, due);
            from = due;
        }
    }

    private static void assertPeriod(final Map period, final LocalDate from, final LocalDate due) {
        assertEquals(date(from), period.get("fromDate"));
        assertEquals(date(due), period.get("dueDate"));
        assertEquals((int) ChronoUnit.DAYS.between(from, due), period.get("daysInPeriod"));
    }

    private void assertTransaction(final Map transaction, final String type, final LocalDate on, final double amount) {
        assertEquals(type, type(transaction));
        assertEquals(date(on), transaction.get("date"));
        assertEquals(date(this.today), transaction.get("submittedOnDate"));
        assertEquals(amount, amount(transaction.get("amount")), 0.001);
        assertFalse((Boolean) transaction.get("manuallyReversed"));
    }

    /** 3000 over three months at a flat 1% a month, unless overridden. */
    private Integer flatProduct(final Map overrides) {
        final Map product = dates("name", Utils.randomNameGenerator("LOAN_DATES_", 6), "shortName", Utils.randomNameGenerator("", 4),
                "currencyCode", "USD", "digitsAfterDecimal", 2, "inMultiplesOf", 0, "principal", 3000, "numberOfRepayments", 3,
                "repaymentEvery", 1, "repaymentFrequencyType", 2, "interestRatePerPeriod", 1, "interestRateFrequencyType", 2,
                "amortizationType", 1, "interestType", 1, "interestCalculationPeriodType", 1, "transactionProcessingStrategyId", 1,
                "accountingRule", 1, "daysInMonthType", 1, "daysInYearType", 1, "isInterestRecalculationEnabled", false);
        product.putAll(overrides);
        return Utils.performServerPost(this.requestSpec, this.ok, url("loanproducts"), json(product), "resourceId");
    }

    private Integer apply(final Integer productId, final LocalDate submittedOn, final LocalDate expectedDisbursementOn,
            final Map overrides) {
        final Map loan = dates("clientId", this.clientId, "productId", productId, "loanType", "individual", "principal", 3000,
                "loanTermFrequency", 3, "loanTermFrequencyType", 2, "numberOfRepayments", 3, "repaymentEvery", 1, "repaymentFrequencyType", 2,
                "interestRatePerPeriod", 1, "amortizationType", 1, "interestType", 1, "interestCalculationPeriodType", 1,
                "transactionProcessingStrategyId", 1, "submittedOnDate", FORMAT.format(submittedOn), "expectedDisbursementDate",
                FORMAT.format(expectedDisbursementOn));
        loan.putAll(overrides);
        return Utils.performServerPost(this.requestSpec, this.ok, url("loans"), json(loan), "loanId");
    }

    private Integer activeLoan(final Integer productId, final LocalDate disbursedOn) {
        return activeLoan(productId, disbursedOn, dates());
    }

    /** Submitted, approved and disbursed on the same day. */
    private Integer activeLoan(final Integer productId, final LocalDate disbursedOn, final Map overrides) {
        final Integer loanId = apply(productId, disbursedOn, disbursedOn, overrides);
        approve(loanId, disbursedOn);
        disburse(loanId, disbursedOn);
        return loanId;
    }

    private void approve(final Integer loanId, final LocalDate on) {
        Utils.performServerPost(this.requestSpec, this.ok, url("loans/" + loanId + "?command=approve"),
                json(dates("approvedOnDate", FORMAT.format(on))), "loanId");
    }

    private void disburse(final Integer loanId, final LocalDate on) {
        Utils.performServerPost(this.requestSpec, this.ok, url("loans/" + loanId + "?command=disburse"),
                json(dates("actualDisbursementDate", FORMAT.format(on))), "loanId");
    }

    private void repay(final Integer loanId, final LocalDate on, final String amount) {
        Utils.performServerPost(this.requestSpec, this.ok, url("loans/" + loanId + "/transactions?command=repayment"),
                json(dates("transactionDate", FORMAT.format(on), "transactionAmount", amount)), "resourceId");
    }

    /** A flat fee on loans, charged at the given time. */
    private Integer charge(final int chargeTimeType, final String amount) {
        final Map charge = new HashMap<>();
        charge.put("name", Utils.randomNameGenerator("LOAN_DATES_CHARGE_", 6));
        charge.put("currencyCode", "USD");
        charge.put("chargeAppliesTo", 1);
        charge.put("chargeTimeType", chargeTimeType);
        charge.put("chargeCalculationType", 1);
        charge.put("chargePaymentMode", 0);
        charge.put("amount", amount);
        charge.put("active", true);
        charge.put("penalty", false);
        charge.put("locale", "en");
        return Utils.performServerPost(this.requestSpec, this.ok, url("charges"), json(charge), "resourceId");
    }

    private Integer savingsAccount(final Integer ownerId, final LocalDate activatedOn, final String deposit) {
        final Map product = dates("name", Utils.randomNameGenerator("LOAN_DATES_SAV_", 6), "shortName", Utils.randomNameGenerator("", 4),
                "description", "loan dates", "currencyCode", "USD", "digitsAfterDecimal", 2, "inMultiplesOf", 0, "nominalAnnualInterestRate", 0,
                "interestCompoundingPeriodType", 1, "interestPostingPeriodType", 4, "interestCalculationType", 1,
                "interestCalculationDaysInYearType", 365, "accountingRule", 1);
        product.remove("dateFormat");
        final Integer productId = Utils.performServerPost(this.requestSpec, this.ok, url("savingsproducts"), json(product), "resourceId");
        final Integer savingsId = Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts"),
                json(dates("clientId", ownerId, "productId", productId, "submittedOnDate", FORMAT.format(activatedOn))), "savingsId");
        Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts/" + savingsId + "?command=approve"),
                json(dates("approvedOnDate", FORMAT.format(activatedOn))), "savingsId");
        Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts/" + savingsId + "?command=activate"),
                json(dates("activatedOnDate", FORMAT.format(activatedOn))), "savingsId");
        Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts/" + savingsId + "/transactions?command=deposit"),
                json(dates("transactionDate", FORMAT.format(activatedOn), "transactionAmount", deposit)), "resourceId");
        return savingsId;
    }

    private Map guarantor(final Integer loanId, final String typeCode) {
        for (final Map guarantor : list("loans/" + loanId + "/guarantors")) {
            if (typeCode.equals(((Map) guarantor.get("guarantorType")).get("code"))) {
                return guarantor;
            }
        }
        throw new AssertionError("no " + typeCode + " guarantor on loan " + loanId);
    }

    private List<Map> disbursementDetails(final Integer loanId) {
        return (List<Map>) get("loans/" + loanId + "?associations=multiDisburseDetails").get("disbursementDetails");
    }

    private Map template(final Integer loanId, final String command) {
        return get("loans/" + loanId + "/transactions/template?command=" + command);
    }

    private Map template(final Integer loanId, final String command, final LocalDate on) {
        return get("loans/" + loanId + "/transactions/template?command=" + command + "&transactionDate=" + on
                + "&dateFormat=yyyy-MM-dd&locale=en");
    }

    private Map timeline(final Integer loanId) {
        return (Map) get("loans/" + loanId).get("timeline");
    }

    private String status(final Integer loanId) {
        return (String) ((Map) get("loans/" + loanId).get("status")).get("code");
    }

    private static String type(final Map transaction) {
        return (String) ((Map) transaction.get("type")).get("code");
    }

    private static double amount(final Object value) {
        return ((Number) value).doubleValue();
    }

    private static Map dates(final Object... namesAndValues) {
        final Map values = values(namesAndValues);
        values.put("dateFormat", "dd MMMM yyyy");
        values.put("locale", "en");
        return values;
    }

    /** The names and values alone, for an entry nested in a request. */
    private static Map values(final Object... namesAndValues) {
        final Map values = new HashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return values;
    }

    private Map get(final String path) {
        return Utils.performServerGet(this.requestSpec, this.ok, url(path), "");
    }

    private List<Map> list(final String path) {
        return Utils.performServerGet(this.requestSpec, this.ok, url(path), "");
    }

    private static List<Integer> date(final LocalDate date) {
        return Arrays.asList(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }

    private static String json(final Map map) {
        return new Gson().toJson(map);
    }

    private static String url(final String path) {
        return API + path + (path.contains("?") ? "&" : "?") + Utils.TENANT_IDENTIFIER;
    }
}
