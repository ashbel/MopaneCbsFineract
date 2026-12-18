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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.loans.LoanApplicationTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanProductTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanTransactionHelper;
import org.apache.fineract.integrationtests.common.savings.SavingsAccountHelper;
import org.apache.fineract.integrationtests.common.savings.SavingsProductHelper;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Dates on loan products and on a client's account summaries, which moved to java.time: a product's start and close
 * dates, the check between them, the status a past close date gives, and the timeline dates of a client's loans and
 * savings accounts.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class LoanProductAndAccountSummaryDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification forbidden;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.forbidden = new ResponseSpecBuilder().expectStatusCode(403).build();
    }

    @Test
    public void loanProductStartAndCloseDates() {
        final Map product = productJson();
        product.put("startDate", "01 March 2016");
        product.put("closeDate", "31 December 2099");
        final Integer productId = Utils.performServerPost(this.requestSpec, this.ok, url("loanproducts"), json(product), "resourceId");
        Map stored = get("loanproducts/" + productId);
        assertEquals(date(2016, 3, 1), stored.get("startDate"));
        assertEquals(date(2099, 12, 31), stored.get("closeDate"));
        assertEquals("loanProduct.active", stored.get("status"));

        final Map closedBeforeStart = productJson();
        closedBeforeStart.put("startDate", "01 March 2016");
        closedBeforeStart.put("closeDate", "28 February 2016");
        Map error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, url("loanproducts"), json(closedBeforeStart),
                "errors"));
        assertEquals("error.msg.loan.product.close.date.cannot.be.before.start.date.close.date",
                error.get("userMessageGlobalisationCode"));
        assertEquals("2016-03-01", argValue(error, 0));
        assertEquals("2016-02-28", argValue(error, 1));

        // the check reads both dates from the request: an update that sends only the close date is not checked
        error = firstError(Utils.performServerPut(this.requestSpec, this.forbidden, url("loanproducts/" + productId),
                json(withDates(Map.of("startDate", "01 March 2016", "closeDate", "29 February 2016"))), "errors"));
        assertEquals("error.msg.loan.product.close.date.cannot.be.before.start.date.close.date",
                error.get("userMessageGlobalisationCode"));
        assertEquals("2016-02-29", argValue(error, 1));

        // a close date in the past makes the product inactive
        final Map changes = Utils.performServerPut(this.requestSpec, this.ok, url("loanproducts/" + productId),
                json(withDates(Map.of("closeDate", "01 January 2017"))), "changes");
        assertEquals("01 January 2017", changes.get("closeDate"));
        stored = get("loanproducts/" + productId);
        assertEquals(date(2017, 1, 1), stored.get("closeDate"));
        assertEquals(date(2016, 3, 1), stored.get("startDate"));
        assertEquals("loanProduct.inActive", stored.get("status"));

        // loans can only be submitted between the product's start and close dates
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2016");
        error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, url("loans"),
                loanApplication(clientId, productId, "29 February 2016"), "errors"));
        assertEquals("error.msg.loan.application.submitted.on.date.cannot.be.before.the.loan.product.start.date",
                error.get("userMessageGlobalisationCode"));
        assertEquals("2016-02-29", argValue(error, 0));
        assertEquals("2016-03-01", argValue(error, 1));
        error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, url("loans"),
                loanApplication(clientId, productId, "02 January 2017"), "errors"));
        assertEquals("error.msg.loan.application.submitted.on.date.cannot.be.after.the.loan.product.close.date",
                error.get("userMessageGlobalisationCode"));
        assertEquals("2017-01-02", argValue(error, 0));
        assertEquals("2017-01-01", argValue(error, 1));

        final Map unchanged = Utils.performServerPut(this.requestSpec, this.ok, url("loanproducts/" + productId),
                json(withDates(Map.of("startDate", "01 March 2016", "closeDate", "01 January 2017"))), "changes");
        assertFalse(unchanged.containsKey("startDate"));
        assertFalse(unchanged.containsKey("closeDate"));
    }

    @Test
    public void clientAccountSummaryDates() {
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2016");
        final LoanTransactionHelper loans = new LoanTransactionHelper(this.requestSpec, this.ok);
        final Integer loanProductId = loans.getLoanProductId(new LoanProductTestBuilder().withPrincipal("1200").withNumberOfRepayments("4")
                .withRepaymentAfterEvery("1").withRepaymentTypeAsMonth().withinterestRatePerPeriod("0").withInterestTypeAsFlat().build(null));
        final Integer loanId = loans.getLoanId(new LoanApplicationTestBuilder().withPrincipal("1200").withLoanTermFrequency("4")
                .withLoanTermFrequencyAsMonths().withNumberOfRepayments("4").withRepaymentEveryAfter("1")
                .withRepaymentFrequencyTypeAsMonths().withInterestRatePerPeriod("0").withInterestTypeAsFlatBalance()
                .withAmortizationTypeAsEqualInstallments().withInterestCalculationPeriodTypeSameAsRepaymentPeriod()
                .withExpectedDisbursementDate("01 February 2016").withSubmittedOnDate("29 January 2016")
                .build(clientId.toString(), loanProductId.toString(), null));
        loans.approveLoan("30 January 2016", loanId);
        loans.disburseLoan("01 February 2016", loanId);

        final SavingsAccountHelper savings = new SavingsAccountHelper(this.requestSpec, this.ok);
        final Integer savingsProductId = SavingsProductHelper.createSavingsProduct(new SavingsProductHelper().build(), this.requestSpec,
                this.ok);
        final Integer savingsId = savings.applyForSavingsApplicationOnDate(clientId, savingsProductId,
                SavingsAccountHelper.ACCOUNT_TYPE_INDIVIDUAL, "02 February 2016");
        savings.approveSavingsOnDate(savingsId, "03 February 2016");
        savings.activateSavingsAccount(savingsId, "04 February 2016");

        final Map accounts = get("clients/" + clientId + "/accounts");
        final Map loan = (Map) ((List) accounts.get("loanAccounts")).get(0);
        assertEquals(loanId, loan.get("id"));
        final Map loanTimeline = (Map) loan.get("timeline");
        assertEquals(date(2016, 1, 29), loanTimeline.get("submittedOnDate"));
        assertEquals(date(2016, 1, 30), loanTimeline.get("approvedOnDate"));
        assertEquals(date(2016, 2, 1), loanTimeline.get("expectedDisbursementDate"));
        assertEquals(date(2016, 2, 1), loanTimeline.get("actualDisbursementDate"));
        assertEquals(date(2016, 6, 1), loanTimeline.get("expectedMaturityDate"));

        final Map account = (Map) ((List) accounts.get("savingsAccounts")).get(0);
        assertEquals(savingsId, account.get("id"));
        final Map savingsTimeline = (Map) account.get("timeline");
        assertEquals(date(2016, 2, 2), savingsTimeline.get("submittedOnDate"));
        assertEquals(date(2016, 2, 3), savingsTimeline.get("approvedOnDate"));
        assertEquals(date(2016, 2, 4), savingsTimeline.get("activatedOnDate"));
    }

    private static String loanApplication(final Integer clientId, final Integer productId, final String submittedOn) {
        return new LoanApplicationTestBuilder().withPrincipal("1200").withLoanTermFrequency("4").withLoanTermFrequencyAsMonths()
                .withNumberOfRepayments("4").withRepaymentEveryAfter("1").withRepaymentFrequencyTypeAsMonths().withInterestRatePerPeriod("0")
                .withInterestTypeAsFlatBalance().withAmortizationTypeAsEqualInstallments().withInterestCalculationPeriodTypeSameAsRepaymentPeriod()
                .withExpectedDisbursementDate(submittedOn).withSubmittedOnDate(submittedOn).build(clientId.toString(), productId.toString(), null);
    }

    private Map productJson() {
        return new Gson().fromJson(new LoanProductTestBuilder().build(null), HashMap.class);
    }

    private Map get(final String path) {
        return Utils.performServerGet(this.requestSpec, this.ok, url(path), "");
    }

    private static Map withDates(final Map values) {
        final Map map = new HashMap(values);
        map.put("dateFormat", "dd MMMM yyyy");
        map.put("locale", "en");
        return map;
    }

    private static String json(final Map map) {
        return new Gson().toJson(map);
    }

    private static List<Integer> date(final int year, final int month, final int day) {
        return Arrays.asList(year, month, day);
    }

    private static String url(final String path) {
        return API + path + "?" + Utils.TENANT_IDENTIFIER;
    }

    private static Map firstError(final Object errors) {
        return (Map) ((List) errors).get(0);
    }

    private static Object argValue(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }
}
