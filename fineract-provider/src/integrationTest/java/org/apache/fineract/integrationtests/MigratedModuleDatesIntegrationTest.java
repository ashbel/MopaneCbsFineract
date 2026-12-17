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
 * Dates of the office and ad hoc query modules as clients see them. Both use java.time rather than Joda-Time; dates
 * must still come out as {@code [year, month, day]} and timestamps as epoch milliseconds, exactly as before.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class MigratedModuleDatesIntegrationTest {

    private static final String OFFICES = "/fineract-provider/api/v1/offices";

    private RequestSpecification requestSpec;
    private ResponseSpecification responseSpec;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.responseSpec = new ResponseSpecBuilder().expectStatusCode(200).build();
    }

    @Test
    public void officeOpeningDateRoundTrips() {
        final OfficeHelper offices = new OfficeHelper(this.requestSpec, this.responseSpec);
        final Integer officeId = offices.createOffice("29 February 2016");
        assertEquals(Arrays.asList(2016, 2, 29), openingDate(officeId));

        offices.updateOffice(officeId, Utils.randomNameGenerator("Office_", 4), "31 January 2017");
        assertEquals(Arrays.asList(2017, 1, 31), openingDate(officeId));

        // the same date again is no change
        final HashMap<String, Object> same = new HashMap<>();
        same.put("openingDate", "31 January 2017");
        same.put("dateFormat", "dd MMMM yyyy");
        same.put("locale", "en");
        final Map changes = Utils.performServerPut(this.requestSpec, this.responseSpec,
                OFFICES + "/" + officeId + "?" + Utils.TENANT_IDENTIFIER, new Gson().toJson(same), "changes");
        assertTrue("changes: " + changes, changes == null || changes.isEmpty());

        final List<Map> all = Utils.performServerGet(this.requestSpec, this.responseSpec, OFFICES + "?" + Utils.TENANT_IDENTIFIER, "");
        for (final Map office : all) {
            if (officeId.equals(office.get("id"))) {
                assertEquals(Arrays.asList(2017, 1, 31), office.get("openingDate"));
            }
        }
    }

    @Test
    public void officeTemplatesDefaultToTheTenantsToday() {
        final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        final List<Integer> expected = Arrays.asList(today.getYear(), today.getMonthValue(), today.getDayOfMonth());
        assertEquals(expected, Utils.performServerGet(this.requestSpec, this.responseSpec,
                OFFICES + "/template?" + Utils.TENANT_IDENTIFIER, "openingDate"));
        assertEquals(expected, Utils.performServerGet(this.requestSpec, this.responseSpec,
                "/fineract-provider/api/v1/officetransactions/template?" + Utils.TENANT_IDENTIFIER, "transactionDate"));
    }

    @Test
    public void adHocQueryTimestampsAreEpochMillis() {
        final HashMap<String, Object> adHoc = new HashMap<>();
        adHoc.put("name", Utils.randomNameGenerator("AdHoc_", 6));
        adHoc.put("query", "select id from m_office");
        adHoc.put("tableName", "m_office_copy");
        adHoc.put("tableFields", "id");
        adHoc.put("isActive", false);
        final long before = System.currentTimeMillis();
        final Integer adHocId = Utils.performServerPost(this.requestSpec, this.responseSpec,
                "/fineract-provider/api/v1/adhocquery?" + Utils.TENANT_IDENTIFIER, new Gson().toJson(adHoc), "resourceId");

        final Object createdOn = Utils.performServerGet(this.requestSpec, this.responseSpec,
                "/fineract-provider/api/v1/adhocquery/" + adHocId + "?" + Utils.TENANT_IDENTIFIER, "createdOn");
        assertTrue("createdOn: " + createdOn, createdOn instanceof Number);
        // MySQL keeps whole seconds; allow for that and for clock drift between test and server
        final long millis = ((Number) createdOn).longValue();
        assertTrue("createdOn " + millis + " not near " + before, Math.abs(millis - before) < 10 * 60 * 1000L);
    }

    private List<Integer> openingDate(final Integer officeId) {
        return Utils.performServerGet(this.requestSpec, this.responseSpec, OFFICES + "/" + officeId + "?" + Utils.TENANT_IDENTIFIER,
                "openingDate");
    }
}
