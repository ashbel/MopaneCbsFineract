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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.Utils;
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
 * Dates on account transfers and standing instructions, which moved to java.time: the transfer template's date, a
 * transfer's date, and a standing instruction's validity dates, its yearly day, the check between the dates and
 * updates to them.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class AccountTransferDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final int SAVINGS = 2;

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification badRequest;
    private Integer clientId;
    private Integer fromSavingsId;
    private Integer toSavingsId;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();

        this.clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2016");
        final Integer productId = SavingsProductHelper.createSavingsProduct(new SavingsProductHelper().build(), this.requestSpec, this.ok);
        this.fromSavingsId = activeSavings(productId);
        this.toSavingsId = activeSavings(productId);
        new SavingsAccountHelper(this.requestSpec, this.ok).depositToSavingsAccount(this.fromSavingsId, "1000", "01 February 2016",
                "resourceId");
    }

    @Test
    public void accountTransferDates() {
        final Map template = Utils.performServerGet(this.requestSpec, this.ok, url("accounttransfers/template") + "&fromAccountType="
                + SAVINGS + "&fromAccountId=" + this.fromSavingsId + "&fromOfficeId=1&fromClientId=" + this.clientId, "");
        assertEquals(asList(today()), template.get("transferDate"));

        final Map transfer = transferAccounts();
        transfer.put("transferDate", "01 March 2016");
        transfer.put("transferAmount", 100);
        transfer.put("transferDescription", "dates");
        // the resource id is the transfer's details record
        final Integer detailId = Utils.performServerPost(this.requestSpec, this.ok, url("accounttransfers"), json(withDates(transfer)),
                "resourceId");
        final List<Map> listed = Utils.performServerGet(this.requestSpec, this.ok, url("accounttransfers") + "&accountDetailId="
                + detailId, "pageItems");
        assertEquals(1, listed.size());
        assertEquals(date(2016, 3, 1), listed.get(0).get("transferDate"));
        final Map stored = get("accounttransfers/" + listed.get(0).get("id"));
        assertEquals(date(2016, 3, 1), stored.get("transferDate"));

        final List<Map> transactions = Utils.performServerGet(this.requestSpec, this.ok,
                url("savingsaccounts/" + this.toSavingsId) + "&associations=transactions", "transactions");
        assertEquals(date(2016, 3, 1), transactions.get(0).get("date"));
    }

    @Test
    public void standingInstructionDates() {
        final Map instruction = standingInstruction();
        instruction.put("validFrom", "01 March 2016");
        instruction.put("validTill", "28 February 2016");
        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("standinginstructions"),
                json(instruction), "errors"));
        assertEquals("validation.msg.standinginstruction.validTill.is.less.than.date", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2016, 2, 28), argValue(error, 0));
        assertEquals(date(2016, 3, 1), argValue(error, 1));

        instruction.put("validTill", "01 March 2030");
        final Integer instructionId = Utils.performServerPost(this.requestSpec, this.ok, url("standinginstructions"), json(instruction),
                "resourceId");
        Map stored = get("standinginstructions/" + instructionId);
        assertEquals(date(2016, 3, 1), stored.get("validFrom"));
        assertEquals(date(2030, 3, 1), stored.get("validTill"));
        assertEquals(Arrays.asList(3, 15), stored.get("recurrenceOnMonthDay"));

        final Map changes = Utils.performServerPut(this.requestSpec, this.ok, url("standinginstructions/" + instructionId)
                + "&command=update", json(withDates(Map.of("validTill", "31 December 2030"))), "changes");
        assertEquals(date(2030, 12, 31), changes.get("validTill"));
        stored = get("standinginstructions/" + instructionId);
        assertEquals(date(2030, 12, 31), stored.get("validTill"));
        assertEquals(date(2016, 3, 1), stored.get("validFrom"));
    }

    private Integer activeSavings(final Integer productId) {
        final SavingsAccountHelper savings = new SavingsAccountHelper(this.requestSpec, this.ok);
        final Integer savingsId = savings.applyForSavingsApplicationOnDate(this.clientId, productId,
                SavingsAccountHelper.ACCOUNT_TYPE_INDIVIDUAL, "01 January 2016");
        savings.approveSavingsOnDate(savingsId, "01 January 2016");
        savings.activateSavingsAccount(savingsId, "01 January 2016");
        return savingsId;
    }

    private Map transferAccounts() {
        final Map map = new HashMap();
        map.put("fromOfficeId", 1);
        map.put("fromClientId", this.clientId);
        map.put("fromAccountId", this.fromSavingsId);
        map.put("fromAccountType", SAVINGS);
        map.put("toOfficeId", 1);
        map.put("toClientId", this.clientId);
        map.put("toAccountId", this.toSavingsId);
        map.put("toAccountType", SAVINGS);
        return map;
    }

    private Map standingInstruction() {
        final Map map = withDates(transferAccounts());
        map.put("name", Utils.randomNameGenerator("SI_", 8));
        map.put("monthDayFormat", "dd MMMM");
        map.put("amount", 100);
        map.put("transferType", 1);
        map.put("priority", 1);
        map.put("status", 1);
        map.put("instructionType", 1);
        map.put("recurrenceType", 1);
        map.put("recurrenceInterval", 1);
        map.put("recurrenceFrequency", 3);
        map.put("recurrenceOnMonthDay", "15 March");
        return map;
    }

    private Map get(final String path) {
        return Utils.performServerGet(this.requestSpec, this.ok, url(path), "");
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

    private static Map firstError(final Object errors) {
        return (Map) ((List) errors).get(0);
    }

    private static Object argValue(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }
}
