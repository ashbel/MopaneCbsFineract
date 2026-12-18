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
import static org.junit.Assert.assertTrue;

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
 * The month and day of annual and monthly fee charges, as clients see them: written as {@code [month, day]}, parsed
 * with the request's {@code monthDayFormat}, reported as a change only when it changes, and taken over by a savings
 * account charge that names none of its own.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class ChargeMonthDayIntegrationTest {

    private static final String CHARGES = "/fineract-provider/api/v1/charges";

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification badRequest;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
    }

    @Test
    public void feeMonthDaysAreParsedStoredAndWritten() {
        final Integer annual = createFee(6, "29 February", null, this.ok, "resourceId");
        final Integer monthly = createFee(7, "15 January", 2, this.ok, "resourceId");
        assertEquals(Arrays.asList(2, 29), charge(annual).get("feeOnMonthDay"));
        assertEquals(Arrays.asList(1, 15), charge(monthly).get("feeOnMonthDay"));
        assertEquals(2, charge(monthly).get("feeInterval"));

        // a change is reported only when the month or the day changes
        Map changes = Utils.performServerPut(this.requestSpec, this.ok, url(CHARGES + "/" + annual), monthDay("31 December"), "changes");
        assertEquals("31 December", changes.get("feeOnMonthDay"));
        assertEquals(Arrays.asList(12, 31), charge(annual).get("feeOnMonthDay"));
        changes = Utils.performServerPut(this.requestSpec, this.ok, url(CHARGES + "/" + annual), monthDay("31 December"), "changes");
        assertTrue(changes.toString(), changes.isEmpty());
        changes = Utils.performServerPut(this.requestSpec, this.ok, url(CHARGES + "/" + annual), monthDay("31 January"), "changes");
        assertEquals("31 January", changes.get("feeOnMonthDay"));
        assertEquals(Arrays.asList(1, 31), charge(annual).get("feeOnMonthDay"));

        // a day the month never has, and a missing month and day
        Map error = firstError(createFee(6, "31 February", null, this.badRequest, "errors"));
        assertEquals("validation.msg.invalid.month.day", error.get("userMessageGlobalisationCode"));
        assertEquals("feeOnMonthDay", error.get("parameterName"));
        assertEquals("31 February", arg(error, 0));
        assertEquals("dd MMMM", arg(error, 1));
        error = firstError(createFee(6, null, null, this.badRequest, "errors"));
        assertEquals("validation.msg.charge.feeOnMonthDay.cannot.be.blank", error.get("userMessageGlobalisationCode"));

        // the list carries the month and day too
        final List<Map> all = Utils.performServerGet(this.requestSpec, this.ok, url(CHARGES), "");
        boolean found = false;
        for (final Map charge : all) {
            if (monthly.equals(charge.get("id"))) {
                assertEquals(Arrays.asList(1, 15), charge.get("feeOnMonthDay"));
                found = true;
            }
        }
        assertTrue(found);
    }

    @Test
    public void savingsChargesTakeTheChargesMonthDay() {
        final Integer annual = createFee(6, "04 March", null, this.ok, "resourceId");
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok);
        final Integer productId = SavingsProductHelper.createSavingsProduct(new SavingsProductHelper().build(), this.requestSpec, this.ok);
        final SavingsAccountHelper savings = new SavingsAccountHelper(this.requestSpec, this.ok);
        final Integer savingsId = savings.applyForSavingsApplication(clientId, productId, "INDIVIDUAL");
        assertNotNull(savingsId);

        // the charge template offers the charge with its month and day
        final List<Map> options = Utils.performServerGet(this.requestSpec, this.ok, "/fineract-provider/api/v1/savingsaccounts/"
                + savingsId + "/charges/template?" + Utils.TENANT_IDENTIFIER, "chargeOptions");
        boolean offered = false;
        for (final Map option : options) {
            if (annual.equals(option.get("chargeId")) || annual.equals(option.get("id"))) {
                assertEquals(Arrays.asList(3, 4), option.get("feeOnMonthDay"));
                offered = true;
            }
        }
        assertTrue(offered);

        // without a month and day of its own, the savings charge takes the charge's
        final Map add = new HashMap();
        add.put("chargeId", annual);
        add.put("amount", 10);
        add.put("locale", "en");
        Utils.performServerPost(this.requestSpec, this.ok, "/fineract-provider/api/v1/savingsaccounts/" + savingsId + "/charges?"
                + Utils.TENANT_IDENTIFIER, new Gson().toJson(add), "resourceId");
        final List<Map> charges = savings.getSavingsCharges(savingsId);
        assertEquals(1, charges.size());
        assertEquals(Arrays.asList(3, 4), charges.get(0).get("feeOnMonthDay"));
    }

    private <T> T createFee(final int chargeTimeType, final String feeOnMonthDay, final Integer feeInterval,
            final ResponseSpecification spec, final String attribute) {
        final Map map = new HashMap();
        map.put("name", Utils.randomNameGenerator("CMD_", 6));
        map.put("chargeAppliesTo", 2);
        map.put("currencyCode", "USD");
        map.put("amount", 10);
        map.put("chargeTimeType", chargeTimeType);
        map.put("chargeCalculationType", 1);
        map.put("active", true);
        map.put("penalty", false);
        map.put("locale", "en");
        if (feeOnMonthDay != null) {
            map.put("feeOnMonthDay", feeOnMonthDay);
            map.put("monthDayFormat", "dd MMMM");
        }
        if (feeInterval != null) {
            map.put("feeInterval", feeInterval);
        }
        return Utils.performServerPost(this.requestSpec, spec, url(CHARGES), new Gson().toJson(map), attribute);
    }

    private Map charge(final Integer id) {
        return Utils.performServerGet(this.requestSpec, this.ok, url(CHARGES + "/" + id), "");
    }

    private static String monthDay(final String value) {
        final Map map = new HashMap();
        map.put("feeOnMonthDay", value);
        map.put("monthDayFormat", "dd MMMM");
        map.put("locale", "en");
        return new Gson().toJson(map);
    }

    private static String url(final String path) {
        return path + "?" + Utils.TENANT_IDENTIFIER;
    }

    private static Map firstError(final Object errors) {
        return (Map) ((List) errors).get(0);
    }

    private static Object arg(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }
}
