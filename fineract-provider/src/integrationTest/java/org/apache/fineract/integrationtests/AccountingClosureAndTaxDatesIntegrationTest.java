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
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.OfficeHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Dates of GL closures, tax components and tax groups, and the periodic accrual run, as clients see them: dates come out
 * as {@code [year, month, day]} and the date rules give the same errors with the same arguments as under Joda-Time.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class AccountingClosureAndTaxDatesIntegrationTest {

    private static final String CLOSURES = "/fineract-provider/api/v1/glclosures";
    private static final String COMPONENTS = "/fineract-provider/api/v1/taxes/component";
    private static final String GROUPS = "/fineract-provider/api/v1/taxes/group";
    private static final ZoneId TENANT_ZONE = ZoneId.of("Asia/Kolkata");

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
    public void glClosureDatesAndRules() {
        final Integer officeId = new OfficeHelper(this.requestSpec, this.ok).createOffice("01 January 2015");
        final Integer november = Utils.performServerPost(this.requestSpec, this.ok, url(CLOSURES), closure(officeId, "30 November 2015"),
                "resourceId");
        final Integer december = Utils.performServerPost(this.requestSpec, this.ok, url(CLOSURES), closure(officeId, "31 December 2015"),
                "resourceId");

        final List<Map> closures = Utils.performServerGet(this.requestSpec, this.ok, CLOSURES + "?officeId=" + officeId + "&"
                + Utils.TENANT_IDENTIFIER, "");
        assertEquals(2, closures.size());
        assertEquals(Arrays.asList(2015, 12, 31), closures.get(0).get("closingDate"));
        assertEquals(Arrays.asList(2015, 11, 30), closures.get(1).get("closingDate"));
        // the audit columns are timestamps read as a day in the server's zone: today there, or the tenant's today
        final List<List<Integer>> today = Arrays.asList(ymd(LocalDate.now(ZoneOffset.UTC)), ymd(LocalDate.now(TENANT_ZONE)),
                ymd(LocalDate.now()));
        assertTrue("createdDate " + closures.get(0).get("createdDate"), today.contains(closures.get(0).get("createdDate")));
        assertTrue("lastUpdatedDate " + closures.get(0).get("lastUpdatedDate"), today.contains(closures.get(0).get("lastUpdatedDate")));
        assertEquals(Arrays.asList(2015, 12, 31), Utils.performServerGet(this.requestSpec, this.ok,
                CLOSURES + "/" + december + "?" + Utils.TENANT_IDENTIFIER, "closingDate"));

        Map error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, url(CLOSURES), closure(officeId, "31 December 2015"),
                "errors"));
        assertEquals("error.msg.glclosure.glcode.duplicate", error.get("userMessageGlobalisationCode"));
        assertEquals(Arrays.asList(2015, 12, 31), arg(error, 1));

        error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, url(CLOSURES), closure(officeId, "15 December 2015"),
                "errors"));
        assertEquals("error.msg.glclosure.invalid.accounting.closed", error.get("userMessageGlobalisationCode"));
        assertEquals("2015-12-31", arg(error, 0));

        error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, url(CLOSURES), closure(officeId, "01 January 2030"),
                "errors"));
        assertEquals("error.msg.glclosure.invalid.future.date", error.get("userMessageGlobalisationCode"));
        assertEquals("2030-01-01", arg(error, 0));

        error = firstError(Utils.performServerDelete(this.requestSpec, this.forbidden, CLOSURES + "/" + november + "?"
                + Utils.TENANT_IDENTIFIER, "errors"));
        assertEquals("error.msg.glclosure.invalid.delete", error.get("userMessageGlobalisationCode"));
        assertEquals("2015-12-31", arg(error, 0));

        Utils.performServerDelete(this.requestSpec, this.ok, CLOSURES + "/" + december + "?" + Utils.TENANT_IDENTIFIER, "resourceId");
        Utils.performServerDelete(this.requestSpec, this.ok, CLOSURES + "/" + november + "?" + Utils.TENANT_IDENTIFIER, "resourceId");
    }

    @Test
    public void taxComponentAndGroupDates() {
        final List<Integer> today = ymd(LocalDate.now(TENANT_ZONE));
        final Integer dated = Utils.performServerPost(this.requestSpec, this.ok, url(COMPONENTS),
                json("name", Utils.randomNameGenerator("TaxDates_", 6), "percentage", "10", "startDate", "01 January 2013"), "resourceId");
        final Integer undated = Utils.performServerPost(this.requestSpec, this.ok, url(COMPONENTS),
                json("name", Utils.randomNameGenerator("TaxDates_", 6), "percentage", "95"), "resourceId");
        assertEquals(Arrays.asList(2013, 1, 1), Utils.performServerGet(this.requestSpec, this.ok,
                COMPONENTS + "/" + dated + "?" + Utils.TENANT_IDENTIFIER, "startDate"));
        assertEquals(today, Utils.performServerGet(this.requestSpec, this.ok, COMPONENTS + "/" + undated + "?" + Utils.TENANT_IDENTIFIER,
                "startDate"));

        // a new rate may only start after today
        Map error = firstError(Utils.performServerPut(this.requestSpec, this.badRequest, COMPONENTS + "/" + dated + "?"
                + Utils.TENANT_IDENTIFIER, json("percentage", "12", "startDate", "01 January 2020"), "errors"));
        assertEquals("validation.msg.tax.component.startDate.is.less.than.date", error.get("userMessageGlobalisationCode"));
        assertEquals(Arrays.asList(2020, 1, 1), arg(error, 0));
        assertEquals(today, arg(error, 1));

        final Integer groupId = Utils.performServerPost(this.requestSpec, this.ok, url(GROUPS), json("name",
                Utils.randomNameGenerator("TaxDates_", 6), "taxComponents", Collections.singletonList(mapping(null, dated, "startDate",
                        "01 January 2013"))), "resourceId");
        List<Map> associations = Utils.performServerGet(this.requestSpec, this.ok, GROUPS + "/" + groupId + "?" + Utils.TENANT_IDENTIFIER,
                "taxAssociations");
        final Integer mappingId = (Integer) associations.get(0).get("id");
        assertEquals(Arrays.asList(2013, 1, 1), associations.get(0).get("startDate"));

        error = firstError(Utils.performServerPut(this.requestSpec, this.badRequest, GROUPS + "/" + groupId + "?" + Utils.TENANT_IDENTIFIER,
                json("taxComponents", Collections.singletonList(mapping(mappingId, dated, "endDate", "01 January 2020"))), "errors"));
        assertTrue(error.toString(), ((String) error.get("userMessageGlobalisationCode")).endsWith(".is.less.than.date"));
        assertEquals(Arrays.asList(2020, 1, 1), arg(error, 0));
        assertEquals(today, arg(error, 1));

        // both dates on one mapping: under Joda the error body could not be written and this was a 500
        final Map both = mapping(mappingId, dated, "endDate", "01 January 2031");
        both.put("startDate", "01 January 2013");
        error = firstError(Utils.performServerPut(this.requestSpec, this.badRequest, GROUPS + "/" + groupId + "?" + Utils.TENANT_IDENTIFIER,
                json("taxComponents", Collections.singletonList(both)), "errors"));
        assertTrue(error.toString(), ((String) error.get("userMessageGlobalisationCode")).endsWith("start.date.end.date.both.should.not.be.present"));
        assertEquals(Arrays.asList(Arrays.asList(2013, 1, 1), Arrays.asList(2031, 1, 1)), arg(error, 1));

        Utils.performServerPut(this.requestSpec, this.ok, GROUPS + "/" + groupId + "?" + Utils.TENANT_IDENTIFIER,
                json("taxComponents", Collections.singletonList(mapping(mappingId, dated, "endDate", "01 January 2031"))), "changes");
        associations = Utils.performServerGet(this.requestSpec, this.ok, GROUPS + "/" + groupId + "?" + Utils.TENANT_IDENTIFIER,
                "taxAssociations");
        assertEquals(Arrays.asList(2013, 1, 1), associations.get(0).get("startDate"));
        assertEquals(Arrays.asList(2031, 1, 1), associations.get(0).get("endDate"));

        // the same component again may only start after the first mapping ends
        error = firstError(Utils.performServerPut(this.requestSpec, this.badRequest, GROUPS + "/" + groupId + "?" + Utils.TENANT_IDENTIFIER,
                json("taxComponents", Collections.singletonList(mapping(null, dated, "startDate", "01 January 2030"))), "errors"));
        assertEquals("validation.msg.tax.group.component.start.date.is.less.than.date", error.get("userMessageGlobalisationCode"));
        assertEquals(Arrays.asList(2030, 1, 1), arg(error, 0));
        assertEquals(Arrays.asList(2031, 1, 1), arg(error, 1));

        // the 100% cap is checked on the day after each component's start date
        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url(GROUPS), json("name",
                Utils.randomNameGenerator("TaxDates_", 6), "taxComponents", Arrays.asList(mapping(null, dated, null, null),
                        mapping(null, undated, null, null))), "errors"));
        assertEquals("validation.msg.tax.group.total.percentage.is.greater.than.max", error.get("userMessageGlobalisationCode"));
    }

    @Test
    public void periodicAccrualRunsOnlyUpToToday() {
        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest,
                url("/fineract-provider/api/v1/runaccruals"), json("tillDate", "01 January 2030"), "errors"));
        assertEquals("validation.msg.periodicaccrual.tillDate.is.greater.than.date", error.get("userMessageGlobalisationCode"));
        assertEquals(Arrays.asList(2030, 1, 1), arg(error, 0));
        assertEquals(ymd(LocalDate.now(TENANT_ZONE)), arg(error, 1));
    }

    private static String url(final String path) {
        return path + "?" + Utils.TENANT_IDENTIFIER;
    }

    private static String closure(final Integer officeId, final String closingDate) {
        return json("officeId", officeId, "closingDate", closingDate, "comments", "closure dates");
    }

    private static Map mapping(final Integer id, final Integer componentId, final String dateName, final String date) {
        final Map map = new HashMap();
        if (id != null) {
            map.put("id", id);
        }
        map.put("taxComponentId", componentId);
        if (dateName != null) {
            map.put(dateName, date);
        }
        return map;
    }

    private static String json(final Object... namesAndValues) {
        final Map map = new HashMap();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            map.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        map.put("dateFormat", "dd MMMM yyyy");
        map.put("locale", "en");
        return new Gson().toJson(map);
    }

    private static Map firstError(final Object errors) {
        return (Map) ((List) errors).get(0);
    }

    private static Object arg(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }

    private static List<Integer> ymd(final LocalDate date) {
        return Arrays.asList(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }
}
