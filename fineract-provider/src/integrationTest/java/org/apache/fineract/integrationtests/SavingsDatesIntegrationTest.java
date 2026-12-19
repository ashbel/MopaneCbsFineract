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
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.SchedulerJobHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.fixeddeposit.FixedDepositAccountHelper;
import org.apache.fineract.integrationtests.common.fixeddeposit.FixedDepositProductHelper;
import org.apache.fineract.integrationtests.common.loans.LoanApplicationTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanProductTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanTransactionHelper;
import org.apache.fineract.integrationtests.common.recurringdeposit.RecurringDepositAccountHelper;
import org.apache.fineract.integrationtests.common.recurringdeposit.RecurringDepositProductHelper;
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
 * The dates the savings, fixed deposit and recurring deposit read side shows: an account's timeline and transactions,
 * how long it has until it turns inactive, dormant or escheat, the job that marks idle accounts, funds held for a loan
 * guarantee, a deposit's maturity, and the checks on a request's dates. Dates are counted from the tenant's today.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class SavingsDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH);

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification badRequest;
    private LocalDate today;
    private Integer clientId;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
        this.today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        this.clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2020");
    }

    @Test
    public void showsAnAccountsTimelineAndTransactions() {
        final Integer savingsId = openAccount(dormancyProduct(), this.today.minusDays(40));
        deposit(savingsId, this.today.minusDays(10), "500");

        final Map account = get("savingsaccounts/" + savingsId + "?associations=all");
        final Map timeline = (Map) account.get("timeline");
        assertEquals(date(this.today.minusDays(50)), timeline.get("submittedOnDate"));
        assertEquals(date(this.today.minusDays(45)), timeline.get("approvedOnDate"));
        assertEquals(date(this.today.minusDays(40)), timeline.get("activatedOnDate"));
        assertEquals("mifos", timeline.get("activatedByUsername"));

        final List<Map> transactions = (List<Map>) account.get("transactions");
        assertEquals(1, transactions.size());
        assertEquals(date(this.today.minusDays(10)), transactions.get(0).get("date"));
        assertEquals(date(this.today), transactions.get(0).get("submittedOnDate"));

        final Map template = get("savingsaccounts/" + savingsId + "/transactions/template");
        assertEquals(date(this.today), template.get("date"));
    }

    @Test
    public void countsTheDaysLeftBeforeAnAccountTurnsInactiveDormantOrEscheat() {
        final Integer productId = dormancyProduct();
        final Integer activeAccount = openAccount(productId, this.today.minusDays(40));
        // counted from the activation date until there is a transaction, then from the last one
        Map account = get("savingsaccounts/" + activeAccount);
        assertEquals(date(this.today.minusDays(40)), account.get("lastActiveTransactionDate"));
        assertEquals(-10, account.get("daysToInactive"));
        assertEquals(20, account.get("daysToDormancy"));
        assertEquals(50, account.get("daysToEscheat"));

        deposit(activeAccount, this.today.minusDays(10), "500");
        account = get("savingsaccounts/" + activeAccount);
        assertEquals(date(this.today.minusDays(10)), account.get("lastActiveTransactionDate"));
        assertEquals(20, account.get("daysToInactive"));
        assertEquals(50, account.get("daysToDormancy"));
        assertEquals(80, account.get("daysToEscheat"));
    }

    @Test
    public void marksIdleAccountsInactiveOrDormant() throws InterruptedException {
        final Integer productId = dormancyProduct();
        final Integer idleFor40Days = openAccount(productId, this.today.minusDays(40));
        final Integer idleFor70Days = openAccount(productId, this.today.minusDays(70));
        final Integer idleFor20Days = openAccount(productId, this.today.minusDays(20));

        new SchedulerJobHelper(this.requestSpec, this.ok).executeJob("Update Savings Dormant Accounts");

        assertEquals("SavingsAccountSubStatusEnum.inactive", subStatus(idleFor40Days));
        assertEquals("SavingsAccountSubStatusEnum.dormant", subStatus(idleFor70Days));
        assertEquals("SavingsAccountSubStatusEnum.none", subStatus(idleFor20Days));
    }

    @Test
    public void refusesAHoldDatedBeforeTheLastTransaction() {
        final Integer savingsId = openAccount(dormancyProduct(), this.today.minusDays(40));
        deposit(savingsId, this.today.minusDays(10), "500");

        final Object errors = Utils.performServerPost(this.requestSpec, this.badRequest,
                url("savingsaccounts/" + savingsId + "/transactions?command=holdAmount"),
                json(dates("transactionDate", FORMAT.format(this.today.minusDays(11)), "transactionAmount", "100")), "errors");
        final Map error = (Map) ((List) errors).get(0);
        assertEquals("validation.msg.savingsaccount.date.validation.msg.date.can.not.be.before.last.transaction.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(this.today.minusDays(10)), ((Map) ((List) error.get("args")).get(0)).get("value"));

        final Integer holdId = Utils.performServerPost(this.requestSpec, this.ok,
                url("savingsaccounts/" + savingsId + "/transactions?command=holdAmount"),
                json(dates("transactionDate", FORMAT.format(this.today.minusDays(5)), "transactionAmount", "100")), "resourceId");
        final Map hold = get("savingsaccounts/" + savingsId + "/transactions/" + holdId);
        assertEquals(date(this.today.minusDays(5)), hold.get("date"));
    }

    @Test
    public void showsFundsHeldForALoanGuarantee() {
        final Integer savingsId = openAccount(dormancyProduct(), this.today.minusDays(40));
        deposit(savingsId, this.today.minusDays(30), "5000");
        final LoanTransactionHelper loans = new LoanTransactionHelper(this.requestSpec, this.ok);
        final Integer productId = loans.getLoanProductId(new LoanProductTestBuilder().withPrincipal("10000.00")
                .withNumberOfRepayments("4").withRepaymentAfterEvery("1").withRepaymentTypeAsWeek().withinterestRatePerPeriod("2")
                .withInterestRateFrequencyTypeAsMonths().withAmortizationTypeAsEqualPrincipalPayment()
                .withInterestTypeAsDecliningBalance().withOnHoldFundDetails("10", "0", "10").build(null));
        final String appliedOn = FORMAT.format(this.today.minusDays(20));
        final Integer loanId = loans.getLoanId(new LoanApplicationTestBuilder().withPrincipal("10000.00").withLoanTermFrequency("4")
                .withLoanTermFrequencyAsWeeks().withNumberOfRepayments("4").withRepaymentEveryAfter("1")
                .withRepaymentFrequencyTypeAsWeeks().withInterestRatePerPeriod("2").withAmortizationTypeAsEqualInstallments()
                .withInterestTypeAsDecliningBalance().withInterestCalculationPeriodTypeSameAsRepaymentPeriod()
                .withExpectedDisbursementDate(appliedOn).withSubmittedOnDate(appliedOn)
                .build(this.clientId.toString(), productId.toString(), null));
        new GuarantorHelper(this.requestSpec, this.ok).createGuarantor(loanId, new GuarantorTestBuilder()
                .existingCustomerWithGuaranteeAmount(this.clientId.toString(), savingsId.toString(), "1000").build());
        loans.approveLoan(FORMAT.format(this.today.minusDays(15)), loanId);

        final Map page = get("savingsaccounts/" + savingsId + "/onholdtransactions");
        final List<Map> held = (List<Map>) page.get("pageItems");
        assertEquals(1, held.size());
        assertEquals(date(this.today.minusDays(15)), held.get(0).get("transactionDate"));
        assertEquals(1000.0f, ((Number) held.get(0).get("amount")).floatValue(), 0.001f);
    }

    @Test
    public void showsWhenAFixedDepositMatures() {
        final LocalDate activatedOn = this.today.minusMonths(1);
        final String productJson = new FixedDepositProductHelper(this.requestSpec, this.ok).withAccountingRuleAsNone()
                .withPeriodRangeChart().build(FORMAT.format(this.today.minusMonths(3)), FORMAT.format(this.today.plusYears(10)));
        final Integer productId = FixedDepositProductHelper.createFixedDepositProduct(productJson, this.requestSpec, this.ok);
        final FixedDepositAccountHelper deposits = new FixedDepositAccountHelper(this.requestSpec, this.ok);
        final Integer accountId = FixedDepositAccountHelper.applyFixedDepositApplication(new FixedDepositAccountHelper(this.requestSpec, this.ok)
                .withSubmittedOnDate(FORMAT.format(activatedOn)).build(this.clientId.toString(), productId.toString(), "1"),
                this.requestSpec, this.ok);
        deposits.approveFixedDeposit(accountId, FORMAT.format(activatedOn));
        deposits.activateFixedDeposit(accountId, FORMAT.format(activatedOn));

        final Map account = get("fixeddepositaccounts/" + accountId);
        assertEquals(date(activatedOn.plusMonths(14)), account.get("maturityDate"));
        assertEquals(date(activatedOn), ((Map) account.get("timeline")).get("activatedOnDate"));
    }

    @Test
    public void showsARecurringDepositsFirstDepositDate() {
        final LocalDate submittedOn = this.today.minusMonths(1);
        final String productJson = new RecurringDepositProductHelper(this.requestSpec, this.ok).withAccountingRuleAsNone()
                .withPeriodRangeChart().build(FORMAT.format(this.today.minusMonths(3)), FORMAT.format(this.today.plusYears(10)));
        final Integer productId = RecurringDepositProductHelper.createRecurringDepositProduct(productJson, this.requestSpec, this.ok);
        final Integer accountId = RecurringDepositAccountHelper.applyRecurringDepositApplication(new RecurringDepositAccountHelper(this.requestSpec, this.ok)
                .withSubmittedOnDate(FORMAT.format(submittedOn)).withExpectedFirstDepositOnDate(FORMAT.format(submittedOn.plusDays(3)))
                .build(this.clientId.toString(), productId.toString(), "1"), this.requestSpec, this.ok);

        final Map account = get("recurringdepositaccounts/" + accountId);
        assertEquals(date(submittedOn.plusDays(3)), account.get("expectedFirstDepositOnDate"));
        assertEquals(date(submittedOn), ((Map) account.get("timeline")).get("submittedOnDate"));
    }

    @Test
    public void asksForAnApprovalDate() {
        final Integer savingsId = Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts"),
                json(dates("clientId", this.clientId, "productId", dormancyProduct(), "submittedOnDate",
                        FORMAT.format(this.today.minusDays(5)))),
                "savingsId");
        final Object errors = Utils.performServerPost(this.requestSpec, this.badRequest,
                url("savingsaccounts/" + savingsId + "?command=approve"), json(dates()), "errors");
        assertEquals("validation.msg.savingsaccountapplication.approvedOnDate.cannot.be.blank",
                ((Map) ((List) errors).get(0)).get("userMessageGlobalisationCode"));
    }

    /** A savings account submitted 10 days and approved 5 days before it was activated. */
    private Integer openAccount(final Integer productId, final LocalDate activatedOn) {
        final Integer savingsId = Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts"),
                json(dates("clientId", this.clientId, "productId", productId, "submittedOnDate", FORMAT.format(activatedOn.minusDays(10)))),
                "savingsId");
        Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts/" + savingsId + "?command=approve"),
                json(dates("approvedOnDate", FORMAT.format(activatedOn.minusDays(5)))), "savingsId");
        Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts/" + savingsId + "?command=activate"),
                json(dates("activatedOnDate", FORMAT.format(activatedOn))), "savingsId");
        return savingsId;
    }

    /** No interest to speak of, inactive after 30 idle days, dormant after 60, escheat after 90. */
    private Integer dormancyProduct() {
        final Map product = new HashMap<>();
        product.put("name", Utils.randomNameGenerator("SAV_DATES_", 6));
        product.put("shortName", Utils.randomNameGenerator("", 4));
        product.put("description", "savings dates");
        product.put("currencyCode", "USD");
        product.put("digitsAfterDecimal", 2);
        product.put("inMultiplesOf", 0);
        product.put("nominalAnnualInterestRate", 0);
        product.put("interestCompoundingPeriodType", 1);
        product.put("interestPostingPeriodType", 4);
        product.put("interestCalculationType", 1);
        product.put("interestCalculationDaysInYearType", 365);
        product.put("accountingRule", 1);
        product.put("isDormancyTrackingActive", true);
        product.put("daysToInactive", 30);
        product.put("daysToDormancy", 60);
        product.put("daysToEscheat", 90);
        product.put("locale", "en");
        return Utils.performServerPost(this.requestSpec, this.ok, url("savingsproducts"), json(product), "resourceId");
    }

    private void deposit(final Integer savingsId, final LocalDate on, final String amount) {
        Utils.performServerPost(this.requestSpec, this.ok, url("savingsaccounts/" + savingsId + "/transactions?command=deposit"),
                json(dates("transactionDate", FORMAT.format(on), "transactionAmount", amount)), "resourceId");
    }

    private String subStatus(final Integer savingsId) {
        return (String) ((Map) get("savingsaccounts/" + savingsId).get("subStatus")).get("code");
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
