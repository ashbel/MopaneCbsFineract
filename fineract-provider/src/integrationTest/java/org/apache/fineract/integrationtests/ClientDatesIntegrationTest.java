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
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.Utils;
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
 * Dates on clients, which moved to java.time: the template, the dates a client is created with, the checks on each
 * lifecycle step and the messages they give, entity incorporation dates, family members, client charges and their
 * transactions, and the savings account opened on activation.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class ClientDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final int CLIENT_CLOSURE_REASON_CODE = 14;
    private static final int CLIENT_REJECT_REASON_CODE = 19;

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
    public void createdClientDates() {
        assertEquals(asList(today()), Utils.performServerGet(this.requestSpec, this.ok, url("clients/template"), "activationDate"));

        final Integer clientId = createClient("active", true, "submittedOnDate", "28 February 2016", "activationDate", "29 February 2016",
                "dateOfBirth", "29 February 1988");
        Map client = get("clients/" + clientId);
        assertEquals(date(2016, 2, 29), client.get("activationDate"));
        assertEquals(date(1988, 2, 29), client.get("dateOfBirth"));
        final Map timeline = (Map) client.get("timeline");
        assertEquals(date(2016, 2, 28), timeline.get("submittedOnDate"));
        assertEquals(date(2016, 2, 29), timeline.get("activatedOnDate"));

        final Map changes = Utils.performServerPut(this.requestSpec, this.ok, url("clients/" + clientId),
                json(withDates(Map.of("dateOfBirth", "01 March 1988"))), "changes");
        assertEquals("01 March 1988", changes.get("dateOfBirth"));
        assertEquals(date(1988, 3, 1), get("clients/" + clientId).get("dateOfBirth"));

        Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("clients"),
                json(client("active", true, "activationDate", "29 February 2016", "dateOfBirth", "01 January 2099")), "errors"));
        assertEquals("validation.msg.client.dateOfBirth.is.greater.than.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2099, 1, 1), argValue(error, 0));
        assertEquals(asList(today()), argValue(error, 1));
        assertEquals("The dateOfBirth must be less than provided date" + today(), error.get("defaultUserMessage"));

        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("clients"),
                json(client("active", true, "submittedOnDate", "01 March 2016", "activationDate", "29 February 2016")), "errors"));
        assertEquals("error.msg.clients.submittedOnDate.after.activation.date", error.get("userMessageGlobalisationCode"));
        assertEquals("2016-03-01", argValue(error, 0));

        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("clients"),
                json(client("active", true, "activationDate", "01 January 2099")), "errors"));
        assertEquals("error.msg.clients.activationDate.in.the.future", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2099, 1, 1), argValue(error, 0));
    }

    @Test
    public void closeAndReactivate() {
        final Integer clientId = createClient("active", true, "submittedOnDate", "28 February 2016", "activationDate", "29 February 2016");
        final Integer reasonId = codeValue(CLIENT_CLOSURE_REASON_CODE);

        Map error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, command("clients/" + clientId, "close"),
                json(withDates(Map.of("closureDate", "28 February 2016", "closureReasonId", reasonId))), "errors"));
        assertEquals("error.msg.client.close.date.cannot.before.client.actvation.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2016, 2, 28), argValue(error, 0));
        assertEquals(date(2016, 2, 29), argValue(error, 1));

        Utils.performServerPost(this.requestSpec, this.ok, command("clients/" + clientId, "close"),
                json(withDates(Map.of("closureDate", "15 March 2016", "closureReasonId", reasonId))), "resourceId");
        assertEquals(date(2016, 3, 15), ((Map) get("clients/" + clientId).get("timeline")).get("closedOnDate"));

        error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, command("clients/" + clientId, "reactivate"),
                json(withDates(Map.of("reactivationDate", "10 March 2016"))), "errors"));
        assertEquals("error.msg.client.reactivation.date.cannot.before.client.closed.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2016, 3, 10), argValue(error, 0));
        assertEquals(date(2016, 3, 15), argValue(error, 1));

        Utils.performServerPost(this.requestSpec, this.ok, command("clients/" + clientId, "reactivate"),
                json(withDates(Map.of("reactivationDate", "20 March 2016"))), "resourceId");
        final Map client = get("clients/" + clientId);
        assertEquals("clientStatusType.pending", ((Map) client.get("status")).get("code"));
        assertEquals(date(2016, 2, 29), client.get("activationDate"));
    }

    @Test
    public void rejectAndUndo() {
        final Integer clientId = createClient("active", false, "submittedOnDate", "28 February 2016");
        final Integer reasonId = codeValue(CLIENT_REJECT_REASON_CODE);

        Map error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, command("clients/" + clientId, "reject"),
                json(withDates(Map.of("rejectionDate", "27 February 2016", "rejectionReasonId", reasonId))), "errors"));
        assertEquals("error.msg.client.rejection.date.cannot.before.client.submitted.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2016, 2, 27), argValue(error, 0));
        assertEquals(date(2016, 2, 28), argValue(error, 1));

        Utils.performServerPost(this.requestSpec, this.ok, command("clients/" + clientId, "reject"),
                json(withDates(Map.of("rejectionDate", "29 February 2016", "rejectionReasonId", reasonId))), "resourceId");
        assertEquals("clientStatusType.rejected", ((Map) get("clients/" + clientId).get("status")).get("code"));

        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, command("clients/" + clientId, "undoRejection"),
                json(withDates(Map.of("reopenedDate", "01 January 2099"))), "errors"));
        assertEquals("validation.msg.client.reopenedDate.is.greater.than.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2099, 1, 1), argValue(error, 0));
        assertEquals(asList(today()), argValue(error, 1));

        error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, command("clients/" + clientId, "undoRejection"),
                json(withDates(Map.of("reopenedDate", "28 February 2016"))), "errors"));
        assertEquals("error.msg.client.reopened.date.cannot.before.client.rejected.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2016, 2, 28), argValue(error, 0));
        assertEquals(date(2016, 2, 29), argValue(error, 1));

        Utils.performServerPost(this.requestSpec, this.ok, command("clients/" + clientId, "undoRejection"),
                json(withDates(Map.of("reopenedDate", "01 March 2016"))), "resourceId");
        assertEquals("clientStatusType.pending", ((Map) get("clients/" + clientId).get("status")).get("code"));
    }

    @Test
    public void entityAndFamilyMemberDates() {
        final Integer constitutionId = codeValue(codeNamed("Constitution"));
        final Map entity = withDates(Map.of("officeId", 1, "legalFormId", 2, "fullname", Utils.randomNameGenerator("Entity_", 8), "active",
                true, "activationDate", "29 February 2016", "clientNonPersonDetails",
                withDates(Map.of("constitutionId", constitutionId, "incorpValidityTillDate", "29 February 2020"))));
        final Integer clientId = Utils.performServerPost(this.requestSpec, this.ok, url("clients"), json(entity), "clientId");
        assertEquals(date(2020, 2, 29), ((Map) get("clients/" + clientId).get("clientNonPersonDetails")).get("incorpValidityTillDate"));

        Utils.performServerPut(this.requestSpec, this.ok, url("clients/" + clientId),
                json(Map.of("clientNonPersonDetails", withDates(Map.of("incorpValidityTillDate", "01 March 2020")))), "resourceId");
        assertEquals(date(2020, 3, 1), ((Map) get("clients/" + clientId).get("clientNonPersonDetails")).get("incorpValidityTillDate"));

        final Integer relationshipId = codeValue(codeNamed("RELATIONSHIP"));
        Utils.performServerPost(this.requestSpec, this.ok, url("clients/" + clientId + "/familymembers"), json(withDates(Map.of("firstName",
                "Family", "lastName", "Member", "relationshipId", relationshipId, "dateOfBirth", "29 February 1980", "isDependent", false))),
                "resourceId");
        final List<Map> members = Utils.performServerGet(this.requestSpec, this.ok, url("clients/" + clientId + "/familymembers"), "");
        assertEquals(1, members.size());
        assertEquals(date(1980, 2, 29), members.get(0).get("dateOfBirth"));
    }

    @Test
    public void clientChargeDates() {
        final Integer clientId = createClient("active", true, "activationDate", "29 February 2016");
        final Integer chargeId = Utils.performServerPost(this.requestSpec, this.ok, url("charges"),
                json(Map.of("active", true, "amount", 100, "chargeAppliesTo", 3, "chargeCalculationType", 1, "chargeTimeType", 2,
                        "currencyCode", "USD", "locale", "en", "monthDayFormat", "dd MMM", "name", Utils.randomNameGenerator("Charge_", 8))),
                "resourceId");
        final String charges = url("clients/" + clientId + "/charges");

        Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, charges,
                json(withDates(Map.of("chargeId", chargeId, "amount", 100, "dueDate", "28 February 2016"))), "errors"));
        assertEquals("validation.msg.CLIENTCHARGE.dueDate.before.activationDate", error.get("userMessageGlobalisationCode"));
        assertEquals("28 February 2016", argValue(error, 0));

        final Integer clientChargeId = Utils.performServerPost(this.requestSpec, this.ok, charges,
                json(withDates(Map.of("chargeId", chargeId, "amount", 100, "dueDate", "01 March 2016"))), "resourceId");
        final String clientCharge = API + "clients/" + clientId + "/charges/" + clientChargeId;
        assertEquals(date(2016, 3, 1), Utils.performServerGet(this.requestSpec, this.ok, clientCharge + "?" + Utils.TENANT_IDENTIFIER, "dueDate"));

        final String pay = clientCharge + "?command=paycharge&" + Utils.TENANT_IDENTIFIER;
        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, pay,
                json(withDates(Map.of("transactionDate", "28 February 2016", "amount", 40))), "errors"));
        assertEquals("validation.msg.CLIENTCHARGE.transaction.before.activationDate", error.get("userMessageGlobalisationCode"));
        assertEquals("28 February 2016", argValue(error, 0));

        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, pay,
                json(withDates(Map.of("transactionDate", "01 January 2099", "amount", 40))), "errors"));
        assertEquals("validation.msg.CLIENTCHARGE.transaction.is.futureDate", error.get("userMessageGlobalisationCode"));
        assertEquals("01 January 2099", argValue(error, 0));

        Utils.performServerPost(this.requestSpec, this.ok, pay, json(withDates(Map.of("transactionDate", "02 March 2016", "amount", 40))),
                "resourceId");
        final List<Map> transactions = Utils.performServerGet(this.requestSpec, this.ok, url("clients/" + clientId + "/transactions"),
                "pageItems");
        assertEquals(1, transactions.size());
        assertEquals(date(2016, 3, 2), transactions.get(0).get("date"));
        assertEquals(asList(today()), transactions.get(0).get("submittedOnDate"));
    }

    @Test
    public void savingsAccountOpenedOnActivation() {
        final Integer productId = SavingsProductHelper.createSavingsProduct(new SavingsProductHelper().build(), this.requestSpec, this.ok);

        final Map active = Utils.performServerPost(this.requestSpec, this.ok, url("clients"),
                json(client("active", true, "activationDate", "29 February 2016", "savingsProductId", productId)), "");
        assertEquals(date(2016, 2, 29), savingsActivatedOn((Integer) active.get("savingsId")));

        final Integer pendingId = createClient("active", false, "submittedOnDate", "28 February 2016", "savingsProductId", productId);
        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, command("clients/" + pendingId, "activate"),
                json(withDates(Map.of("activationDate", "27 February 2016"))), "errors"));
        assertEquals("error.msg.clients.submittedOnDate.after.activation.date", error.get("userMessageGlobalisationCode"));
        assertEquals("2016-02-28", argValue(error, 0));

        final Integer savingsId = Utils.performServerPost(this.requestSpec, this.ok, command("clients/" + pendingId, "activate"),
                json(withDates(Map.of("activationDate", "01 March 2016"))), "savingsId");
        assertEquals(date(2016, 3, 1), savingsActivatedOn(savingsId));
        assertEquals(date(2016, 3, 1), get("clients/" + pendingId).get("activationDate"));
    }

    private Object savingsActivatedOn(final Integer savingsId) {
        return ((Map) get("savingsaccounts/" + savingsId).get("timeline")).get("activatedOnDate");
    }

    private Integer createClient(final Object... keysAndValues) {
        return Utils.performServerPost(this.requestSpec, this.ok, url("clients"), json(client(keysAndValues)), "clientId");
    }

    private Integer codeNamed(final String name) {
        return Utils.performServerGet(this.requestSpec, this.ok, url("codes"), "find { it.name == '" + name + "' }.id");
    }

    private Integer codeValue(final Integer codeId) {
        return Utils.performServerPost(this.requestSpec, this.ok, url("codes/" + codeId + "/codevalues"),
                json(Map.of("name", Utils.randomNameGenerator("Value_", 8), "isActive", true)), "subResourceId");
    }

    private Map get(final String path) {
        return Utils.performServerGet(this.requestSpec, this.ok, url(path), "");
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private static List<Integer> asList(final LocalDate date) {
        return date(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }

    private static Map client(final Object... keysAndValues) {
        final Map map = withDates(Map.of("officeId", 1, "legalFormId", 1, "firstname", "Dates", "lastname",
                Utils.randomNameGenerator("Client_", 8)));
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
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
