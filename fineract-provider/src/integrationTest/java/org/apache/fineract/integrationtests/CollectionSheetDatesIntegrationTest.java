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
import static org.junit.Assert.assertNotNull;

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
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Dates on collection sheets, which moved to java.time: the due date a sheet is generated for, the meeting-date check
 * on a center's sheet, the future-date check on an individual sheet, and the date of the repayments a saved sheet makes.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class CollectionSheetDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification badRequest;
    private ResponseSpecification forbidden;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
        this.forbidden = new ResponseSpecBuilder().expectStatusCode(403).build();
    }

    @Test
    public void individualCollectionSheet() {
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2016");
        final Integer loanId = monthlyLoan(clientId);
        final String sheet = API + "collectionsheet?" + Utils.TENANT_IDENTIFIER;

        final Map generated = Utils.performServerPost(this.requestSpec, this.ok, sheet + "&command=generateCollectionSheet",
                json(withDates(Map.of("officeId", 1, "transactionDate", "01 March 2016"))), "");
        assertEquals(date(2016, 3, 1), generated.get("dueDate"));
        final Map client = ((List<Map>) generated.get("clients")).stream().filter(c -> clientId.equals(c.get("clientId"))).findFirst()
                .orElseThrow(() -> new AssertionError("client " + clientId + " not on the sheet"));
        final Map loan = ((List<Map>) client.get("loans")).stream().filter(l -> loanId.equals(l.get("loanId"))).findFirst()
                .orElseThrow(() -> new AssertionError("loan " + loanId + " not on the sheet"));
        assertEquals(300.0, ((Number) loan.get("totalDue")).doubleValue(), 0.001);

        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, sheet + "&command=saveCollectionSheet",
                json(withDates(Map.of("transactionDate", "01 January 2099"))), "errors"));
        assertEquals("validation.msg.collectionsheet.transactionDate.is.greater.than.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2099, 1, 1), argValue(error, 0));
        assertEquals(asList(today()), argValue(error, 1));

        Utils.performServerPost(this.requestSpec, this.ok, sheet + "&command=saveCollectionSheet", json(withDates(Map.of("transactionDate",
                "01 March 2016", "bulkRepaymentTransactions", List.of(Map.of("loanId", loanId, "transactionAmount", 300))))), "");
        final List<Map> transactions = Utils.performServerGet(this.requestSpec, this.ok,
                url("loans/" + loanId) + "&associations=transactions", "transactions");
        final Map repayment = transactions.stream().filter(t -> Boolean.TRUE.equals(((Map) t.get("type")).get("repayment"))).findFirst()
                .orElseThrow(() -> new AssertionError("no repayment on loan " + loanId));
        assertEquals(date(2016, 3, 1), repayment.get("date"));
        assertEquals(300.0, ((Number) repayment.get("amount")).doubleValue(), 0.001);
    }

    @Test
    public void centerCollectionSheet() {
        final Integer centerId = Utils.performServerPost(this.requestSpec, this.ok, url("centers"), json(withDates(Map.of("officeId", 1,
                "name", Utils.randomNameGenerator("Center_", 8), "active", true, "activationDate", "01 March 2016"))), "resourceId");
        // weekly meetings on Mondays
        final Integer calendarId = Utils.performServerPost(this.requestSpec, this.ok, url("centers/" + centerId + "/calendars"),
                json(withDates(Map.of("title", "meeting", "typeId", 1, "startDate", "07 March 2016", "frequency", 2, "interval", 1,
                        "repeatsOnDay", 1, "repeating", true))), "resourceId");

        final Map generated = Utils.performServerPost(this.requestSpec, this.ok, command("centers/" + centerId, "generateCollectionSheet"),
                json(withDates(Map.of("calendarId", calendarId, "transactionDate", "14 March 2016"))), "");
        assertEquals(date(2016, 3, 14), generated.get("dueDate"));

        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden,
                command("centers/" + centerId, "saveCollectionSheet"),
                json(withDates(Map.of("calendarId", calendarId, "transactionDate", "15 March 2016"))), "errors"));
        assertEquals("error.msg.calendar.meeting.not.valid.recurring.date", error.get("userMessageGlobalisationCode"));
        assertEquals("2016-03-15", argValue(error, 0));

        final Map saved = Utils.performServerPost(this.requestSpec, this.ok, command("centers/" + centerId, "saveCollectionSheet"),
                json(withDates(Map.of("calendarId", calendarId, "transactionDate", "14 March 2016"))), "");
        assertEquals(centerId, saved.get("resourceId"));
        final List<Map> meetings = Utils.performServerGet(this.requestSpec, this.ok, url("centers/" + centerId + "/meetings"), "");
        assertNotNull(meetings);
        assertEquals(1, meetings.size());
        assertEquals(date(2016, 3, 14), meetings.get(0).get("meetingDate"));
    }

    @Test
    public void groupCollectionSheet() {
        final Integer groupId = Utils.performServerPost(this.requestSpec, this.ok, url("groups"), json(withDates(Map.of("officeId", 1,
                "name", Utils.randomNameGenerator("Group_", 8), "active", true, "activationDate", "01 March 2016"))), "groupId");
        final Integer calendarId = Utils.performServerPost(this.requestSpec, this.ok, url("groups/" + groupId + "/calendars"),
                json(withDates(Map.of("title", "meeting", "typeId", 1, "startDate", "07 March 2016", "frequency", 2, "interval", 1,
                        "repeatsOnDay", 1, "repeating", true))), "resourceId");

        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden,
                command("groups/" + groupId, "generateCollectionSheet"),
                json(withDates(Map.of("calendarId", calendarId, "transactionDate", "15 March 2016"))), "errors"));
        assertEquals("error.msg.calendar.collectionsheet.not.valid.recurring.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2016, 3, 15), argValue(error, 0));
        assertEquals("The date '2016-03-15' is not a valid meeting date.", error.get("defaultUserMessage"));

        final Map generated = Utils.performServerPost(this.requestSpec, this.ok, command("groups/" + groupId, "generateCollectionSheet"),
                json(withDates(Map.of("calendarId", calendarId, "transactionDate", "14 March 2016"))), "");
        assertEquals(date(2016, 3, 14), generated.get("dueDate"));
    }

    private Integer monthlyLoan(final Integer clientId) {
        final LoanTransactionHelper loans = new LoanTransactionHelper(this.requestSpec, this.ok);
        final Integer productId = loans.getLoanProductId(new LoanProductTestBuilder().withPrincipal("1200").withNumberOfRepayments("4")
                .withRepaymentAfterEvery("1").withRepaymentTypeAsMonth().withinterestRatePerPeriod("0").withInterestTypeAsFlat().build(null));
        final Integer loanId = loans.getLoanId(new LoanApplicationTestBuilder().withPrincipal("1200").withLoanTermFrequency("4")
                .withLoanTermFrequencyAsMonths().withNumberOfRepayments("4").withRepaymentEveryAfter("1")
                .withRepaymentFrequencyTypeAsMonths().withInterestRatePerPeriod("0").withInterestTypeAsFlatBalance()
                .withAmortizationTypeAsEqualInstallments().withInterestCalculationPeriodTypeSameAsRepaymentPeriod()
                .withExpectedDisbursementDate("01 February 2016").withSubmittedOnDate("01 February 2016")
                .build(clientId.toString(), productId.toString(), null));
        loans.approveLoan("01 February 2016", loanId);
        loans.disburseLoan("01 February 2016", loanId);
        return loanId;
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of(Utils.TENANT_TIME_ZONE));
    }

    private static List<Integer> asList(final LocalDate date) {
        return date(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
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

    private static String command(final String path, final String command) {
        return url(path) + "&command=" + command;
    }

    private static Map firstError(final Object errors) {
        return (Map) ((List) errors).get(0);
    }

    private static Object argValue(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }
}
