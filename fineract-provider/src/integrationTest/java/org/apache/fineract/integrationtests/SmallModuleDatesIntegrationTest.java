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

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.charges.ChargesHelper;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Dates in the small modules moved to java.time together: client addresses (both the address API, with the request's
 * date format, and addresses sent with a new client, as {@code yyyy-MM-dd}), the global configuration date value and
 * entity-to-entity mappings. Their dates come out as before, and malformed dates give the same errors.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class SmallModuleDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final int ADDRESS_TYPE_CODE = 29;
    private static final int ENABLE_ADDRESS_CONFIG = 31;
    /** backdate-penalties-enabled: a flag, so its date value is never read. */
    private static final int DATE_UNUSED_CONFIG = 24;
    private static final int OFFICE_ACCESS_TO_CHARGES = 3;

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
    public void clientAddressDates() {
        final Integer addressType = Utils.performServerPost(this.requestSpec, this.ok, url("codes/" + ADDRESS_TYPE_CODE + "/codevalues"),
                new Gson().toJson(Map.of("name", Utils.randomNameGenerator("Home_", 6), "isActive", true)), "subResourceId");

        // the address API parses the request's date format
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2016");
        final Map address = withDates(Map.of("street", "1 Main", "city", "Harare", "isActive", true, "createdOn", "29 February 2016",
                "updatedOn", "01 March 2016"));
        Utils.performServerPost(this.requestSpec, this.ok, url("client/" + clientId + "/addresses") + "&type=" + addressType,
                new Gson().toJson(address), "resourceId");
        Map stored = onlyAddress(clientId);
        assertEquals("Feb 29, 2016", stored.get("createdOn"));
        assertEquals("Mar 1, 2016", stored.get("updatedOn"));

        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("client/" + clientId + "/addresses")
                + "&type=" + addressType, new Gson().toJson(withDates(Map.of("street", "2 Main", "isActive", true, "createdOn",
                        "30 February 2016"))), "errors"));
        assertEquals("validation.msg.invalid.dateFormat.format", error.get("userMessageGlobalisationCode"));
        assertEquals("createdOn", error.get("parameterName"));

        // a new client's addresses carry yyyy-MM-dd dates, one-digit months and days included
        setEnabled(ENABLE_ADDRESS_CONFIG, true);
        try {
            final Map embedded = Map.of("addressTypeId", addressType, "street", "3 Main", "isActive", true, "createdOn", "2016-02-29",
                    "updatedOn", "2016-3-1");
            final Map client = withDates(Map.of("officeId", 1, "legalFormId", 1, "firstname", "Address", "lastname",
                    Utils.randomNameGenerator("Dates_", 6), "active", true, "activationDate", "01 January 2016", "address",
                    Collections.singletonList(embedded)));
            final Integer withAddress = Utils.performServerPost(this.requestSpec, this.ok, url("clients"), new Gson().toJson(client),
                    "clientId");
            stored = onlyAddress(withAddress);
            assertEquals("Feb 29, 2016", stored.get("createdOn"));
            assertEquals("Mar 1, 2016", stored.get("updatedOn"));
        } finally {
            setEnabled(ENABLE_ADDRESS_CONFIG, false);
        }
    }

    @Test
    public void configurationDateValue() {
        // Every configuration takes a date value. Only the organisation start date's is read, by loan accruals, so the
        // test uses one whose date nothing reads, and puts back what it found.
        final String config = url("configurations/" + DATE_UNUSED_CONFIG);
        final String original = Utils.performServerGet(this.requestSpec, this.ok, config, "dateValue");
        try {
            Utils.performServerPut(this.requestSpec, this.ok, config,
                    new Gson().toJson(withDates(Map.of("dateValue", "01 March 2016"))), "resourceId");
            assertEquals("Mar 1, 2016", Utils.performServerGet(this.requestSpec, this.ok, config, "dateValue"));
            final Map changes = Utils.performServerPut(this.requestSpec, this.ok, config,
                    new Gson().toJson(withDates(Map.of("dateValue", "29 February 2016"))), "changes");
            assertTrue(changes.toString(), changes.containsKey("dateValue"));
            assertEquals("Feb 29, 2016", Utils.performServerGet(this.requestSpec, this.ok, config, "dateValue"));

            final Map error = firstError(Utils.performServerPut(this.requestSpec, this.badRequest, config,
                    new Gson().toJson(withDates(Map.of("dateValue", "30 February 2016"))), "errors"));
            assertEquals("validation.msg.invalid.dateFormat.format", error.get("userMessageGlobalisationCode"));
            assertEquals("dateValue", error.get("parameterName"));
            assertEquals("Feb 29, 2016", Utils.performServerGet(this.requestSpec, this.ok, config, "dateValue"));
        } finally {
            // the API cannot clear a date value, so one that was empty stays set: harmless, as nothing reads it
            if (original != null) {
                final Map restore = new HashMap(Map.of("dateValue", original, "dateFormat", "MMM d, yyyy", "locale", "en"));
                Utils.performServerPut(this.requestSpec, this.ok, config, new Gson().toJson(restore), "resourceId");
            }
        }
    }

    @Test
    public void entityMappingDates() {
        final Integer chargeId = ChargesHelper.createCharges(this.requestSpec, this.ok, ChargesHelper.getSavingsSpecifiedDueDateJSON());
        final String mappings = url("entitytoentitymapping/" + OFFICE_ACCESS_TO_CHARGES);
        final Integer mapId = Utils.performServerPost(this.requestSpec, this.ok, mappings,
                new Gson().toJson(withDates(Map.of("fromId", 1, "toId", chargeId, "startDate", "29 February 2016", "endDate",
                        "31 December 2016"))), "resourceId");
        try {
            final List<Map> found = Utils.performServerGet(this.requestSpec, this.ok, API + "entitytoentitymapping/"
                    + OFFICE_ACCESS_TO_CHARGES + "/1/" + chargeId + "?" + Utils.TENANT_IDENTIFIER, "");
            assertEquals(1, found.size());
            assertEquals("Feb 29, 2016", found.get(0).get("startDate"));
            assertEquals("Dec 31, 2016", found.get(0).get("endDate"));

            final Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, mappings,
                    new Gson().toJson(withDates(Map.of("fromId", 1, "toId", chargeId, "startDate", "31 February 2016"))), "errors"));
            assertEquals("validation.msg.invalid.dateFormat.format", error.get("userMessageGlobalisationCode"));
            assertEquals("startDate", error.get("parameterName"));
        } finally {
            Utils.performServerDelete(this.requestSpec, this.ok, url("entitytoentitymapping/" + mapId), "resourceId");
        }
    }

    private Map onlyAddress(final Integer clientId) {
        final List<Map> addresses = Utils.performServerGet(this.requestSpec, this.ok, url("client/" + clientId + "/addresses"), "");
        assertEquals(1, addresses.size());
        return addresses.get(0);
    }

    private void setEnabled(final int configId, final boolean enabled) {
        Utils.performServerPut(this.requestSpec, this.ok, url("configurations/" + configId),
                new Gson().toJson(Collections.singletonMap("enabled", enabled)), "resourceId");
    }

    private static Map withDates(final Map values) {
        final Map map = new HashMap(values);
        map.put("dateFormat", "dd MMMM yyyy");
        map.put("locale", "en");
        return map;
    }

    private static String url(final String path) {
        return API + path + "?" + Utils.TENANT_IDENTIFIER;
    }

    private static Map firstError(final Object errors) {
        return (Map) ((List) errors).get(0);
    }
}
