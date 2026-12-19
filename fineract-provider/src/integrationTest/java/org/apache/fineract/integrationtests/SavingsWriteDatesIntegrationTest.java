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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.SchedulerJobHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.fixeddeposit.FixedDepositAccountHelper;
import org.apache.fineract.integrationtests.common.fixeddeposit.FixedDepositProductHelper;
import org.apache.fineract.integrationtests.common.organisation.StaffHelper;
import org.apache.fineract.integrationtests.common.recurringdeposit.RecurringDepositAccountHelper;
import org.apache.fineract.integrationtests.common.recurringdeposit.RecurringDepositProductHelper;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * The dates the savings, fixed deposit and recurring deposit write side works with: interest posted at the end of each
 * posting period, the checks on approval, activation, transaction, closing and field officer dates, undone and adjusted
 * transactions, the due dates of specified-date, annual and monthly fees as they are paid and waived, a fixed deposit
 * closed early or on maturity, and the installments of a recurring deposit that starts on the 31st. Dates are counted
 * from the tenant's today.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class SavingsWriteDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification badRequest;
    private ResponseSpecification forbidden;
    private LocalDate today;
    private Integer clientId;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
        this.forbidden = new ResponseSpecBuilder().expectStatusCode(403).build();
        this.today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        this.clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2020");
    }

    @Test
    public void postsInterestOnTheDayAfterEachMonthEnds() {
        // 36.5% a year compounded monthly is 0.1% of the balance a day
        final Integer productId = savingsProduct(36.5, 4);
        final LocalDate activatedOn = this.today.withDayOfMonth(1).minusMonths(3);
        final Integer savingsId = openAccount(productId, activatedOn);
        deposit(savingsId, activatedOn, "10000");

        post("savingsaccounts/" + savingsId + "?command=calculateInterest", dates());
        Map summary = (Map) get("savingsaccounts/" + savingsId).get("summary");
        assertEquals(date(this.today), summary.get("lastInterestCalculationDate"));
        assertEquals(0.0, amount(summary.get("totalInterestPosted")), 0.001);
        assertTrue(amount(summary.get("totalInterestEarned")) > 0);

        post("savingsaccounts/" + savingsId + "?command=postInterest", dates());
        final List<Map> postings = transactions(savingsId, "savingsAccountTransactionType.interestPosting");
        Collections.reverse(postings);
        assertEquals(3, postings.size());
        BigDecimal balance = new BigDecimal("10000.00");
        BigDecimal posted = BigDecimal.ZERO;
        for (int month = 0; month < 3; month++) {
            final LocalDate periodStart = activatedOn.plusMonths(month);
            final BigDecimal interest = balance.multiply(BigDecimal.valueOf(periodStart.lengthOfMonth()))
                    .divide(BigDecimal.valueOf(1000)).setScale(2, RoundingMode.HALF_EVEN);
            balance = balance.add(interest);
            posted = posted.add(interest);
            final Map posting = postings.get(month);
            assertEquals(date(periodStart.plusMonths(1)), posting.get("date"));
            assertEquals(interest.doubleValue(), amount(posting.get("amount")), 0.001);
            assertEquals(balance.doubleValue(), amount(posting.get("runningBalance")), 0.001);
        }
        summary = (Map) get("savingsaccounts/" + savingsId).get("summary");
        assertEquals(posted.doubleValue(), amount(summary.get("totalInterestPosted")), 0.001);
        assertEquals(balance.doubleValue(), amount(summary.get("accountBalance")), 0.001);
    }

    @Test
    public void refusesDepositsAndWithdrawalsBeforeActivationOrInTheFuture() {
        final LocalDate activatedOn = this.today.minusDays(40);
        final Integer savingsId = openAccount(savingsProduct(0, 1), activatedOn);
        for (final String command : Arrays.asList("deposit", "withdrawal")) {
            Map error = transactionError(savingsId, command, activatedOn.minusDays(1));
            assertEquals("error.msg.savingsaccount.transaction.before.activation.date", error.get("userMessageGlobalisationCode"));
            assertEquals("transactionDate", error.get("parameterName"));
            assertEquals(FORMAT.format(activatedOn.minusDays(1)), arg(error, 0));
            assertEquals(FORMAT.format(activatedOn), arg(error, 1));

            error = transactionError(savingsId, command, this.today.plusDays(1));
            assertEquals("error.msg.savingsaccount.transaction.in.the.future", error.get("userMessageGlobalisationCode"));
            assertEquals(FORMAT.format(this.today.plusDays(1)), arg(error, 0));
        }
    }

    @Test
    public void undoesAndAdjustsTransactions() {
        final Integer savingsId = openAccount(savingsProduct(0, 1), this.today.minusDays(40));
        deposit(savingsId, this.today.minusDays(30), "1000");
        final Integer secondDeposit = deposit(savingsId, this.today.minusDays(20), "500");
        final Integer withdrawal = transact(savingsId, "withdrawal", this.today.minusDays(10), "300");

        post("savingsaccounts/" + savingsId + "/transactions/" + secondDeposit + "?command=undo",
                dates("transactionDate", FORMAT.format(this.today.minusDays(20)), "transactionAmount", 0));
        final Integer adjusted = Utils.performServerPost(this.requestSpec, this.ok,
                url("savingsaccounts/" + savingsId + "/transactions/" + withdrawal + "?command=modify"),
                json(dates("transactionDate", FORMAT.format(this.today.minusDays(10)), "transactionAmount", "200")), "resourceId");

        final Map undone = get("savingsaccounts/" + savingsId + "/transactions/" + secondDeposit);
        assertEquals(true, undone.get("reversed"));
        assertEquals(date(this.today.minusDays(20)), undone.get("date"));
        final Map replaced = get("savingsaccounts/" + savingsId + "/transactions/" + withdrawal);
        assertEquals(true, replaced.get("reversed"));
        final Map adjustment = get("savingsaccounts/" + savingsId + "/transactions/" + adjusted);
        assertEquals(false, adjustment.get("reversed"));
        assertEquals(date(this.today.minusDays(10)), adjustment.get("date"));
        assertEquals(200.0, amount(adjustment.get("amount")), 0.001);
        assertEquals(800.0, amount(adjustment.get("runningBalance")), 0.001);
        assertEquals(800.0, amount(((Map) get("savingsaccounts/" + savingsId).get("summary")).get("accountBalance")), 0.001);
    }

    @Test
    public void closesAnAccountOnADateAfterItsLastTransaction() {
        final Integer savingsId = openAccount(savingsProduct(0, 1), this.today.minusDays(40));
        deposit(savingsId, this.today.minusDays(10), "800");

        final Object errors = Utils.performServerPost(this.requestSpec, this.badRequest, url("savingsaccounts/" + savingsId + "?command=close"),
                json(dates("closedOnDate", FORMAT.format(this.today.minusDays(15)))), "errors");
        final Map error = (Map) ((List) errors).get(0);
        assertEquals("validation.msg.savingsaccount.close.closedOnDate.must.be.after.last.transaction.date",
                error.get("userMessageGlobalisationCode"));
        assertEquals(date(this.today.minusDays(15)), arg(error, 0));

        post("savingsaccounts/" + savingsId + "?command=close",
                dates("closedOnDate", FORMAT.format(this.today.minusDays(5)), "withdrawBalance", true));
        final Map account = get("savingsaccounts/" + savingsId);
        assertEquals("savingsAccountStatusType.closed", ((Map) account.get("status")).get("code"));
        assertEquals(date(this.today.minusDays(5)), ((Map) account.get("timeline")).get("closedOnDate"));
        final List<Map> withdrawals = transactions(savingsId, "savingsAccountTransactionType.withdrawal");
        assertEquals(1, withdrawals.size());
        assertEquals(date(this.today.minusDays(5)), withdrawals.get(0).get("date"));
        assertEquals(800.0, amount(withdrawals.get(0).get("amount")), 0.001);
        assertEquals(0.0, amount(withdrawals.get(0).get("runningBalance")), 0.001);
    }

    @Test
    public void checksApprovalAndActivationDates() {
        final LocalDate submittedOn = this.today.minusDays(10);
        final Integer savingsId = Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts"),
                json(dates("clientId", this.clientId, "productId", savingsProduct(0, 1), "submittedOnDate", FORMAT.format(submittedOn))),
                "savingsId");

        Map error = commandError(savingsId, "approve", "approvedOnDate", submittedOn.minusDays(1));
        assertEquals("validation.msg.savingsaccount.approval.cannot.be.before.submittal.date", error.get("userMessageGlobalisationCode"));
        assertEquals(FORMAT.format(submittedOn), arg(error, 0));
        error = commandError(savingsId, "approve", "approvedOnDate", this.today.plusDays(1));
        assertEquals("validation.msg.savingsaccount.approval.cannot.be.a.future.date", error.get("userMessageGlobalisationCode"));
        assertNull(arg(error, 0));

        final LocalDate approvedOn = this.today.minusDays(8);
        post("savingsaccounts/" + savingsId + "?command=approve", dates("approvedOnDate", FORMAT.format(approvedOn)));
        error = commandError(savingsId, "activate", "activatedOnDate", approvedOn.minusDays(1));
        assertEquals("validation.msg.savingsaccount.activate.cannot.be.before.approval.date", error.get("userMessageGlobalisationCode"));
        assertEquals(FORMAT.format(approvedOn), arg(error, 0));
        error = commandError(savingsId, "activate", "activatedOnDate", this.today.plusDays(1));
        assertEquals("validation.msg.savingsaccount.activate.cannot.be.a.future.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(this.today.plusDays(1)), arg(error, 0));

        post("savingsaccounts/" + savingsId + "?command=activate", dates("activatedOnDate", FORMAT.format(approvedOn)));
        final Map timeline = (Map) get("savingsaccounts/" + savingsId).get("timeline");
        assertEquals(date(approvedOn), timeline.get("approvedOnDate"));
        assertEquals(date(approvedOn), timeline.get("activatedOnDate"));
    }

    @Test
    public void paysAndWaivesSpecifiedDueDateAndMonthlyFees() {
        final LocalDate activatedOn = this.today.withDayOfMonth(1).minusMonths(4);
        final String feeOnMonthDay = MONTH_DAY.format(activatedOn.withDayOfMonth(15));
        final Integer savingsId = openAccount(savingsProduct(0, 1), activatedOn);
        deposit(savingsId, activatedOn, "1000");

        final Integer specified = addCharge(savingsId, savingsCharge(2, null, null), 25,
                dates("dueDate", FORMAT.format(this.today.minusDays(20))));
        final Map monthlyFeeDetails = new HashMap();
        monthlyFeeDetails.put("feeOnMonthDay", feeOnMonthDay);
        monthlyFeeDetails.put("feeInterval", 2);
        final Integer monthly = addCharge(savingsId, savingsCharge(7, feeOnMonthDay, 2), 40, monthlyFeeDetails);

        assertEquals(date(this.today.minusDays(20)), charge(savingsId, specified).get("dueDate"));
        Map monthlyFee = charge(savingsId, monthly);
        assertEquals(date(activatedOn.withDayOfMonth(15)), monthlyFee.get("dueDate"));
        assertEquals(Arrays.asList(activatedOn.getMonthValue(), 15), monthlyFee.get("feeOnMonthDay"));
        assertEquals(2, monthlyFee.get("feeInterval"));

        payCharge(savingsId, monthly, 40, this.today.minusDays(3));
        assertEquals(date(activatedOn.withDayOfMonth(15).plusMonths(2)), charge(savingsId, monthly).get("dueDate"));
        post("savingsaccounts/" + savingsId + "/charges/" + monthly + "?command=waive", dates());
        monthlyFee = charge(savingsId, monthly);
        assertEquals(date(activatedOn.withDayOfMonth(15).plusMonths(4)), monthlyFee.get("dueDate"));
        assertEquals(40.0, amount(monthlyFee.get("amountPaid")), 0.001);
        assertEquals(40.0, amount(monthlyFee.get("amountWaived")), 0.001);

        payCharge(savingsId, specified, 25, this.today.minusDays(2));
        final Map specifiedFee = charge(savingsId, specified);
        assertEquals(date(this.today.minusDays(20)), specifiedFee.get("dueDate"));
        assertEquals(0.0, amount(specifiedFee.get("amountOutstanding")), 0.001);

        final List<Map> payments = transactions(savingsId, "savingsAccountTransactionType.payCharge");
        assertEquals(2, payments.size());
        assertEquals(date(this.today.minusDays(2)), payments.get(0).get("date"));
        assertEquals(date(this.today.minusDays(3)), payments.get(1).get("date"));
        assertEquals(935.0, amount(payments.get(0).get("runningBalance")), 0.001);
        final List<Map> waivers = transactions(savingsId, "savingsAccountTransactionType.waiveCharge");
        assertEquals(1, waivers.size());
        assertEquals(date(this.today), waivers.get(0).get("date"));
    }

    @Test
    public void paysAnAnnualFeeOnlyOnItsDueDate() {
        final LocalDate activatedOn = this.today.withDayOfMonth(1).minusMonths(4);
        final LocalDate dueOn = activatedOn.withDayOfMonth(15);
        final String feeOnMonthDay = MONTH_DAY.format(dueOn);
        final Integer savingsId = openAccount(savingsProduct(0, 1), activatedOn);
        deposit(savingsId, activatedOn, "1000");
        final Map annualFeeDetails = new HashMap();
        annualFeeDetails.put("feeOnMonthDay", feeOnMonthDay);
        final Integer annual = addCharge(savingsId, savingsCharge(6, feeOnMonthDay, null), 30, annualFeeDetails);
        assertEquals(date(dueOn), charge(savingsId, annual).get("dueDate"));

        Map error = payChargeError(savingsId, annual, activatedOn.minusDays(1));
        assertEquals("validation.msg.savingsaccount.transaction.before.activationDate", error.get("userMessageGlobalisationCode"));
        assertEquals("dueDate", error.get("parameterName"));
        assertEquals(FORMAT.format(activatedOn), arg(error, 0));
        error = payChargeError(savingsId, annual, this.today.plusDays(1));
        assertEquals("validation.msg.savingsaccount.transaction.is.futureDate", error.get("userMessageGlobalisationCode"));
        assertEquals(FORMAT.format(this.today.plusDays(1)), arg(error, 0));
        error = payChargeError(savingsId, annual, dueOn.plusDays(1));
        assertEquals("validation.msg.savingsaccount.invalid.date", error.get("userMessageGlobalisationCode"));

        payCharge(savingsId, annual, 30, dueOn);
        final Map annualFee = charge(savingsId, annual);
        assertEquals(date(dueOn.plusYears(1)), annualFee.get("dueDate"));
        assertEquals(30.0, amount(annualFee.get("amountPaid")), 0.001);
        final List<Map> fees = transactions(savingsId, "savingsAccountTransactionType.annualFee");
        assertEquals(1, fees.size());
        assertEquals(date(dueOn), fees.get(0).get("date"));
        assertEquals(970.0, amount(fees.get(0).get("runningBalance")), 0.001);

        // the old due date no longer matches the charge
        error = payChargeError(savingsId, annual, dueOn);
        assertEquals("validation.msg.savingsaccount.invalid.date", error.get("userMessageGlobalisationCode"));
    }

    @Test
    public void assignsAndUnassignsAFieldOfficerOnDates() {
        final LocalDate activatedOn = this.today.minusDays(40);
        final LocalDate submittedOn = activatedOn.minusDays(10);
        final Integer savingsId = openAccount(savingsProduct(0, 1), activatedOn);
        final Integer first = StaffHelper.createStaff(this.requestSpec, this.ok);
        final Integer second = StaffHelper.createStaff(this.requestSpec, this.ok);

        Map error = officerError(savingsId, "assignSavingsOfficer", assignment(null, first, submittedOn.minusDays(1)));
        assertEquals("error.msg.savings.assignment.date.cannot.be.before.savings.submitted.date", error.get("userMessageGlobalisationCode"));
        assertEquals("The Savings Officer assignment date (" + submittedOn.minusDays(1) + ") cannot be before savings submitted date ("
                + submittedOn + ").", error.get("developerMessage"));
        assertEquals(date(submittedOn.minusDays(1)), arg(error, 0));
        assertEquals(date(submittedOn), arg(error, 1));
        error = officerError(savingsId, "assignSavingsOfficer", assignment(null, first, this.today.plusDays(1)));
        assertEquals("error.msg.savings.assignment.date.cannot.be.a.future.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(this.today.plusDays(1)), arg(error, 0));

        post("savingsaccounts/" + savingsId + "?command=assignSavingsOfficer", assignment(null, first, this.today.minusDays(30)));
        assertEquals(first, get("savingsaccounts/" + savingsId).get("fieldOfficerId"));

        error = officerError(savingsId, "unassignSavingsOfficer", dates("unassignedDate", FORMAT.format(this.today.minusDays(31))));
        assertEquals("error.msg.savings.savingsofficer.unassign.date.cannot.be.before.assignment.date",
                error.get("userMessageGlobalisationCode"));
        assertEquals(savingsId, arg(error, 0));
        assertEquals(first, arg(error, 1));
        assertEquals(date(this.today.minusDays(30)), arg(error, 2));
        assertEquals(date(this.today.minusDays(31)), arg(error, 3));
        error = officerError(savingsId, "unassignSavingsOfficer", dates("unassignedDate", FORMAT.format(this.today.plusDays(1))));
        assertEquals("error.msg.savings.savingsofficer.unassign.date.cannot.be.a.future.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(this.today.plusDays(1)), arg(error, 0));

        post("savingsaccounts/" + savingsId + "?command=assignSavingsOfficer", assignment(first, second, this.today.minusDays(20)));
        assertEquals(second, get("savingsaccounts/" + savingsId).get("fieldOfficerId"));
        error = officerError(savingsId, "assignSavingsOfficer", assignment(second, first, this.today.minusDays(25)));
        assertEquals("error.msg.savings.assignment.date.is.before.last.assignment.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(this.today.minusDays(25)), arg(error, 1));

        post("savingsaccounts/" + savingsId + "?command=unassignSavingsOfficer",
                dates("unassignedDate", FORMAT.format(this.today.minusDays(10))));
        assertEquals(0, get("savingsaccounts/" + savingsId).get("fieldOfficerId"));
        error = officerError(savingsId, "assignSavingsOfficer", assignment(null, first, this.today.minusDays(15)));
        assertEquals("error.msg.savings.assignment.date.cannot.be.before.previous.unassignement.date",
                error.get("userMessageGlobalisationCode"));
        assertEquals(date(this.today.minusDays(15)), arg(error, 0));
        assertEquals(date(this.today.minusDays(10)), arg(error, 1));
    }

    @Test
    public void closesAFixedDepositEarlyWithThePenalRate() {
        final LocalDate activatedOn = this.today.minusDays(60);
        final LocalDate closedOn = this.today.minusDays(5);
        final FixedDepositAccountHelper deposits = new FixedDepositAccountHelper(this.requestSpec, this.ok);
        final Integer accountId = fixedDeposit(activatedOn, "14");
        assertEquals(date(activatedOn.plusMonths(14)), get("fixeddepositaccounts/" + accountId).get("maturityDate"));

        final Map premature = deposits.calculatePrematureAmountForFixedDeposit(accountId, FORMAT.format(closedOn));
        final double maturityAmount = amount(premature.get("maturityAmount"));
        // 7% for a 14 month term less the 2% penalty, compounded at each month end
        double expected = 100000;
        for (LocalDate from = activatedOn; from.isBefore(closedOn);) {
            final LocalDate nextMonth = from.withDayOfMonth(1).plusMonths(1);
            final LocalDate to = nextMonth.isBefore(closedOn) ? nextMonth : closedOn;
            expected *= 1 + 0.05 * ChronoUnit.DAYS.between(from, to) / 365;
            from = to;
        }
        assertEquals(expected, maturityAmount, 0.01);

        deposits.prematureCloseForFixedDeposit(accountId, FORMAT.format(closedOn), "100", null, "resourceId");
        final Map account = get("fixeddepositaccounts/" + accountId + "?associations=all");
        assertEquals("savingsAccountStatusType.pre.mature.closure", ((Map) account.get("status")).get("code"));
        assertEquals(date(closedOn), account.get("maturityDate"));
        assertEquals(maturityAmount, amount(account.get("maturityAmount")), 0.01);
        assertEquals(date(closedOn), ((Map) account.get("timeline")).get("closedOnDate"));
        final List<Map> transactions = (List<Map>) account.get("transactions");
        assertEquals(3, transactions.size());
        for (final Map transaction : transactions) {
            final String type = (String) ((Map) transaction.get("transactionType")).get("code");
            if (type.endsWith("interestPosting")) {
                assertEquals(date(closedOn), transaction.get("date"));
                assertEquals(maturityAmount - 100000, amount(transaction.get("amount")), 0.01);
            } else if (type.endsWith("withdrawal")) {
                assertEquals(date(closedOn), transaction.get("date"));
                assertEquals(maturityAmount, amount(transaction.get("amount")), 0.01);
            } else {
                assertEquals(date(activatedOn), transaction.get("date"));
            }
        }
    }

    @Test
    public void closesAFixedDepositOnMaturity() throws InterruptedException {
        final LocalDate activatedOn = this.today.minusMonths(6);
        final LocalDate maturesOn = activatedOn.plusMonths(6);
        final Integer accountId = fixedDeposit(activatedOn, "6");
        Map account = get("fixeddepositaccounts/" + accountId);
        assertEquals(date(maturesOn), account.get("maturityDate"));
        final double maturityAmount = amount(account.get("maturityAmount"));

        final Object errors = Utils.performServerPost(this.requestSpec, this.badRequest, url("fixeddepositaccounts/" + accountId + "?command=close"),
                json(dates("closedOnDate", FORMAT.format(maturesOn), "onAccountClosureId", 100)), "errors");
        assertEquals("validation.msg.fixeddepositaccount.close.not.in.matured.state",
                ((Map) ((List) errors).get(0)).get("userMessageGlobalisationCode"));

        new SchedulerJobHelper(this.requestSpec, this.ok).executeJob("Update Deposit Accounts Maturity details");
        account = get("fixeddepositaccounts/" + accountId + "?associations=all");
        assertEquals("savingsAccountStatusType.matured", ((Map) account.get("status")).get("code"));
        assertEquals(maturityAmount, amount(((Map) account.get("summary")).get("accountBalance")), 0.01);
        // interest is posted on the first of each month and on the maturity date
        final List<List<Integer>> expectedPostings = new ArrayList<>();
        for (LocalDate first = activatedOn.withDayOfMonth(1).plusMonths(1); first.isBefore(maturesOn); first = first.plusMonths(1)) {
            expectedPostings.add(date(first));
        }
        expectedPostings.add(date(maturesOn));
        final List<List<Integer>> postings = new ArrayList<>();
        for (final Map posting : transactions((List<Map>) account.get("transactions"), "savingsAccountTransactionType.interestPosting")) {
            postings.add((List<Integer>) posting.get("date"));
        }
        Collections.reverse(postings);
        assertEquals(expectedPostings, postings);

        post("fixeddepositaccounts/" + accountId + "?command=close",
                dates("closedOnDate", FORMAT.format(maturesOn), "onAccountClosureId", 100));
        account = get("fixeddepositaccounts/" + accountId + "?associations=all");
        assertEquals("savingsAccountStatusType.closed", ((Map) account.get("status")).get("code"));
        assertEquals(date(maturesOn), ((Map) account.get("timeline")).get("closedOnDate"));
        final List<Map> withdrawals = transactions((List<Map>) account.get("transactions"), "savingsAccountTransactionType.withdrawal");
        assertEquals(1, withdrawals.size());
        assertEquals(date(maturesOn), withdrawals.get(0).get("date"));
        assertEquals(maturityAmount, amount(withdrawals.get(0).get("amount")), 0.01);
    }

    @Test
    public void endsAFixedDepositStartedOnThe31stAtTheMonthEnd() {
        final LocalDate activatedOn = lastThirtyFirstBeforeAShorterMonth(6);
        final Integer accountId = fixedDeposit(activatedOn, "6");
        final Map account = get("fixeddepositaccounts/" + accountId);
        assertTrue(activatedOn.plusMonths(6).getDayOfMonth() < 31);
        assertEquals(date(activatedOn.plusMonths(6)), account.get("maturityDate"));
        assertEquals(date(activatedOn), ((Map) account.get("timeline")).get("activatedOnDate"));
    }

    @Test
    public void schedulesRecurringDepositsFromThe31stOneMonthAfterTheOther() {
        final LocalDate startsOn = lastThirtyFirstBeforeAShorterMonth(6);
        final LocalDate maturesOn = startsOn.plusMonths(6);
        final String productJson = new RecurringDepositProductHelper(this.requestSpec, this.ok).withAccountingRuleAsNone()
                .withPeriodRangeChart().build(FORMAT.format(this.today.minusYears(1)), FORMAT.format(this.today.plusYears(10)));
        final Integer productId = RecurringDepositProductHelper.createRecurringDepositProduct(productJson, this.requestSpec, this.ok);
        final RecurringDepositAccountHelper deposits = new RecurringDepositAccountHelper(this.requestSpec, this.ok);
        final Integer accountId = RecurringDepositAccountHelper.applyRecurringDepositApplication(new RecurringDepositAccountHelper(this.requestSpec, this.ok)
                .withSubmittedOnDate(FORMAT.format(startsOn)).withExpectedFirstDepositOnDate(FORMAT.format(startsOn)).withDepositPeriod("6")
                .build(this.clientId.toString(), productId.toString(), "1"), this.requestSpec, this.ok);
        deposits.approveRecurringDeposit(accountId, FORMAT.format(startsOn));
        deposits.activateRecurringDeposit(accountId, FORMAT.format(startsOn));

        // each installment falls a month after the one before it, so after a short month they stay on the earlier day
        final List<LocalDate> installments = new ArrayList<>();
        for (LocalDate dueOn = startsOn; dueOn.isBefore(maturesOn); dueOn = dueOn.plusMonths(1)) {
            installments.add(dueOn);
        }
        Map account = get("recurringdepositaccounts/" + accountId);
        assertEquals(date(maturesOn), account.get("maturityDate"));
        assertEquals(date(startsOn), account.get("expectedFirstDepositOnDate"));
        assertEquals(installments.size() * 2000.0, amount(account.get("depositAmount")), 0.001);

        final Object errors = Utils.performServerPost(this.requestSpec, this.badRequest,
                url("recurringdepositaccounts/" + accountId + "/transactions?command=deposit"),
                json(dates("transactionDate", FORMAT.format(startsOn.minusDays(1)), "transactionAmount", 2000)), "errors");
        final Map error = (Map) ((List) errors).get(0);
        assertEquals("error.msg.recurringdepositaccount.transaction.before.activation.date", error.get("userMessageGlobalisationCode"));
        assertEquals(FORMAT.format(startsOn.minusDays(1)), arg(error, 0));
        assertEquals(FORMAT.format(startsOn), arg(error, 1));

        deposits.depositToRecurringDepositAccount(accountId, 2000f, FORMAT.format(startsOn));
        int overdue = 0;
        for (final LocalDate dueOn : installments.subList(1, installments.size())) {
            if (dueOn.isBefore(this.today)) {
                overdue++;
            }
        }
        account = get("recurringdepositaccounts/" + accountId);
        assertEquals(overdue, account.get("noOfOverdueInstallments"));
        if (overdue == 0) {
            assertNull(account.get("totalOverdueAmount"));
        } else {
            assertEquals(overdue * 2000.0, amount(account.get("totalOverdueAmount")), 0.001);
        }
    }

    /** A savings account submitted 10 days and approved 5 days before it was activated. */
    private Integer openAccount(final Integer productId, final LocalDate activatedOn) {
        final Integer savingsId = Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts"),
                json(dates("clientId", this.clientId, "productId", productId, "submittedOnDate", FORMAT.format(activatedOn.minusDays(10)))),
                "savingsId");
        post("savingsaccounts/" + savingsId + "?command=approve", dates("approvedOnDate", FORMAT.format(activatedOn.minusDays(5))));
        post("savingsaccounts/" + savingsId + "?command=activate", dates("activatedOnDate", FORMAT.format(activatedOn)));
        return savingsId;
    }

    /** Interest on the daily balance, posted monthly, 365 days a year. */
    private Integer savingsProduct(final double nominalAnnualInterestRate, final int compoundingPeriodType) {
        final Map product = new HashMap<>();
        product.put("name", Utils.randomNameGenerator("SAV_WRITE_DATES_", 6));
        product.put("shortName", Utils.randomNameGenerator("", 4));
        product.put("description", "savings write dates");
        product.put("currencyCode", "USD");
        product.put("digitsAfterDecimal", 2);
        product.put("inMultiplesOf", 0);
        product.put("nominalAnnualInterestRate", nominalAnnualInterestRate);
        product.put("interestCompoundingPeriodType", compoundingPeriodType);
        product.put("interestPostingPeriodType", 4);
        product.put("interestCalculationType", 1);
        product.put("interestCalculationDaysInYearType", 365);
        product.put("accountingRule", 1);
        product.put("locale", "en");
        return Utils.performServerPost(this.requestSpec, this.ok, url("savingsproducts"), json(product), "resourceId");
    }

    /** A 100,000 fixed deposit, submitted, approved and activated on the same day. */
    private Integer fixedDeposit(final LocalDate activatedOn, final String depositPeriodInMonths) {
        final String productJson = new FixedDepositProductHelper(this.requestSpec, this.ok).withAccountingRuleAsNone()
                .withPeriodRangeChart().build(FORMAT.format(this.today.minusYears(1)), FORMAT.format(this.today.plusYears(10)));
        final Integer productId = FixedDepositProductHelper.createFixedDepositProduct(productJson, this.requestSpec, this.ok);
        final FixedDepositAccountHelper deposits = new FixedDepositAccountHelper(this.requestSpec, this.ok);
        final Integer accountId = FixedDepositAccountHelper.applyFixedDepositApplication(new FixedDepositAccountHelper(this.requestSpec, this.ok)
                .withSubmittedOnDate(FORMAT.format(activatedOn)).withDepositPeriod(depositPeriodInMonths)
                .build(this.clientId.toString(), productId.toString(), "1"), this.requestSpec, this.ok);
        deposits.approveFixedDeposit(accountId, FORMAT.format(activatedOn));
        deposits.activateFixedDeposit(accountId, FORMAT.format(activatedOn));
        return accountId;
    }

    /** The latest past 31st whose date the given number of months later falls in a shorter month. */
    private LocalDate lastThirtyFirstBeforeAShorterMonth(final int months) {
        LocalDate date = this.today.minusDays(1);
        while (date.getDayOfMonth() != 31 || date.plusMonths(months).getDayOfMonth() == 31) {
            date = date.minusDays(1);
        }
        return date;
    }

    private Integer deposit(final Integer savingsId, final LocalDate on, final String amount) {
        return transact(savingsId, "deposit", on, amount);
    }

    private Integer transact(final Integer savingsId, final String command, final LocalDate on, final String amount) {
        return Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts/" + savingsId + "/transactions?command=" + command),
                json(dates("transactionDate", FORMAT.format(on), "transactionAmount", amount)), "resourceId");
    }

    private Map transactionError(final Integer savingsId, final String command, final LocalDate on) {
        final Object errors = Utils.performServerPost(this.requestSpec, this.badRequest,
                url("savingsaccounts/" + savingsId + "/transactions?command=" + command),
                json(dates("transactionDate", FORMAT.format(on), "transactionAmount", "100")), "errors");
        return (Map) ((List) errors).get(0);
    }

    private Map commandError(final Integer savingsId, final String command, final String dateName, final LocalDate on) {
        final Object errors = Utils.performServerPost(this.requestSpec, this.badRequest, url("savingsaccounts/" + savingsId + "?command=" + command),
                json(dates(dateName, FORMAT.format(on))), "errors");
        return (Map) ((List) errors).get(0);
    }

    private Map officerError(final Integer savingsId, final String command, final Map body) {
        final Object errors = Utils.performServerPost(this.requestSpec, this.forbidden, url("savingsaccounts/" + savingsId + "?command=" + command),
                json(body), "errors");
        return (Map) ((List) errors).get(0);
    }

    private static Map assignment(final Integer fromStaffId, final Integer toStaffId, final LocalDate on) {
        return dates("fromSavingsOfficerId", fromStaffId, "toSavingsOfficerId", toStaffId, "assignmentDate", FORMAT.format(on));
    }

    /** A flat 10 USD savings charge of the given charge time type. */
    private Integer savingsCharge(final int chargeTimeType, final String feeOnMonthDay, final Integer feeInterval) {
        final Map charge = new HashMap<>();
        charge.put("name", Utils.randomNameGenerator("SAV_FEE_", 6));
        charge.put("currencyCode", "USD");
        charge.put("chargeAppliesTo", 2);
        charge.put("chargeTimeType", chargeTimeType);
        charge.put("chargeCalculationType", 1);
        charge.put("chargePaymentMode", 0);
        charge.put("amount", 10);
        charge.put("active", true);
        charge.put("locale", "en");
        charge.put("monthDayFormat", "dd MMM");
        if (feeOnMonthDay != null) {
            charge.put("feeOnMonthDay", feeOnMonthDay);
        }
        if (feeInterval != null) {
            charge.put("feeInterval", feeInterval);
        }
        return Utils.performServerPost(this.requestSpec, this.ok, url("charges"), json(charge), "resourceId");
    }

    private Integer addCharge(final Integer savingsId, final Integer chargeId, final int amount, final Map details) {
        final Map body = new HashMap(details);
        body.put("chargeId", chargeId);
        body.put("amount", amount);
        body.put("monthDayFormat", "dd MMM");
        body.put("dateFormat", "dd MMMM yyyy");
        body.put("locale", "en");
        return Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts/" + savingsId + "/charges"), json(body), "resourceId");
    }

    private Map charge(final Integer savingsId, final Integer savingsChargeId) {
        return get("savingsaccounts/" + savingsId + "/charges/" + savingsChargeId);
    }

    private void payCharge(final Integer savingsId, final Integer savingsChargeId, final int amount, final LocalDate on) {
        Utils.performServerPost(this.requestSpec, this.ok,
                url("savingsaccounts/" + savingsId + "/charges/" + savingsChargeId + "?command=paycharge"),
                json(dates("amount", amount, "dueDate", FORMAT.format(on))), "savingsId");
    }

    private Map payChargeError(final Integer savingsId, final Integer savingsChargeId, final LocalDate on) {
        final Object errors = Utils.performServerPost(this.requestSpec, this.badRequest,
                url("savingsaccounts/" + savingsId + "/charges/" + savingsChargeId + "?command=paycharge"),
                json(dates("amount", 30, "dueDate", FORMAT.format(on))), "errors");
        return (Map) ((List) errors).get(0);
    }

    /** The account's transactions of one type, newest first. */
    private List<Map> transactions(final Integer savingsId, final String typeCode) {
        return transactions((List<Map>) get("savingsaccounts/" + savingsId + "?associations=transactions").get("transactions"), typeCode);
    }

    private static List<Map> transactions(final List<Map> transactions, final String typeCode) {
        final List<Map> matching = new ArrayList<>();
        for (final Map transaction : transactions) {
            if (typeCode.equals(((Map) transaction.get("transactionType")).get("code")) && !Boolean.TRUE.equals(transaction.get("reversed"))) {
                matching.add(transaction);
            }
        }
        return matching;
    }

    private static Object arg(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }

    private static double amount(final Object value) {
        return ((Number) value).doubleValue();
    }

    private void post(final String path, final Map body) {
        Utils.performServerPost(this.requestSpec, this.ok, url(path), json(body), "");
    }

    private static Map dates(final Object... namesAndValues) {
        final Map values = new HashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        values.put("dateFormat", "dd MMMM yyyy");
        values.put("locale", "en");
        return values;
    }

    private Map get(final String path) {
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
