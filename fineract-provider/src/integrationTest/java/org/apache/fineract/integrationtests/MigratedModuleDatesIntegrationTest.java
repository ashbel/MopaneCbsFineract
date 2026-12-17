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
import org.apache.fineract.integrationtests.common.accounting.AccountHelper;
import org.apache.fineract.integrationtests.common.accounting.FinancialActivityAccountHelper;
import org.apache.fineract.integrationtests.common.organisation.StaffHelper;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Dates of the modules moved from Joda-Time to java.time, as clients see them: offices, ad hoc queries, tellers and
 * cashiers, data tables and provisioning entries. Dates must still come out as {@code [year, month, day]} and timestamps
 * as epoch milliseconds, exactly as before.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class MigratedModuleDatesIntegrationTest {

    private static final String OFFICES = "/fineract-provider/api/v1/offices";
    private static final String TELLERS = "/fineract-provider/api/v1/tellers";
    private static final int CASH_AT_MAINVAULT = 101;
    private static final int CASH_AT_TELLER = 102;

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

    @Test
    public void tellerDatesRoundTrip() {
        final Integer tellerId = createTeller("29 February 2016", null);
        assertEquals(Arrays.asList(2016, 2, 29), tellerField(tellerId, "startDate"));

        // the same date again is no change
        assertTrue(updateTeller(tellerId, "29 February 2016", null).isEmpty());

        final Map changes = updateTeller(tellerId, "01 February 2016", "31 December 2016");
        assertEquals("01 February 2016", changes.get("startDate"));
        assertEquals("31 December 2016", changes.get("endDate"));
        assertEquals(Arrays.asList(2016, 2, 1), tellerField(tellerId, "startDate"));
        assertEquals(Arrays.asList(2016, 12, 31), tellerField(tellerId, "endDate"));
    }

    @Test
    public void cashierAndCashAllocationDates() {
        final Integer tellerId = createTeller("01 February 2016", "31 December 2016");
        final Integer staffId = StaffHelper.createStaff(this.requestSpec, this.responseSpec);
        final HashMap<String, Object> cashier = new HashMap<>();
        cashier.put("staffId", staffId);
        cashier.put("description", "cashier");
        cashier.put("startDate", "01 March 2016");
        cashier.put("endDate", "31 March 2016");
        cashier.put("isFullDay", true);
        cashier.put("dateFormat", "dd MMMM yyyy");
        cashier.put("locale", "en");
        final String cashiers = TELLERS + "/" + tellerId + "/cashiers";
        final Integer cashierId = Utils.performServerPost(this.requestSpec, this.responseSpec,
                cashiers + "?" + Utils.TENANT_IDENTIFIER, new Gson().toJson(cashier), "subResourceId");

        // java.util.Date fields, written by Gson's default date format, as before
        final List<Map> listed = Utils.performServerGet(this.requestSpec, this.responseSpec,
                cashiers + "?fromdate=20160301&todate=20160331&" + Utils.TENANT_IDENTIFIER, "cashiers");
        final Map listedCashier = listed.stream().filter(c -> cashierId.equals(c.get("id"))).findFirst().get();
        assertTrue("" + listedCashier, String.valueOf(listedCashier.get("startDate")).startsWith("Mar 1, 2016"));
        assertTrue("" + listedCashier, String.valueOf(listedCashier.get("endDate")).startsWith("Mar 31, 2016"));

        final Map same = Utils.performServerPut(this.requestSpec, this.responseSpec,
                cashiers + "/" + cashierId + "?" + Utils.TENANT_IDENTIFIER, new Gson().toJson(cashier), "changes");
        assertTrue("changes: " + same, same == null || same.isEmpty());

        final FinancialActivityAccountHelper mappings = new FinancialActivityAccountHelper(this.requestSpec);
        final List<Integer> created = new java.util.ArrayList<>();
        try {
            mapCashAccount(mappings, CASH_AT_MAINVAULT, created);
            mapCashAccount(mappings, CASH_AT_TELLER, created);
            final HashMap<String, Object> allocation = new HashMap<>();
            allocation.put("txnDate", "15 March 2016");
            allocation.put("txnAmount", "100");
            allocation.put("currencyCode", "USD");
            allocation.put("txnNote", "allocation");
            allocation.put("dateFormat", "dd MMMM yyyy");
            allocation.put("locale", "en");
            Utils.performServerPost(this.requestSpec, this.responseSpec,
                    cashiers + "/" + cashierId + "/allocate?" + Utils.TENANT_IDENTIFIER, new Gson().toJson(allocation), "subResourceId");

            final List<Map> txns = Utils.performServerGet(this.requestSpec, this.responseSpec, cashiers + "/" + cashierId
                    + "/summaryandtransactions?currencyCode=USD&" + Utils.TENANT_IDENTIFIER, "cashierTransactions.pageItems");
            assertEquals(1, txns.size());
            assertTrue("" + txns.get(0), String.valueOf(txns.get(0).get("txnDate")).startsWith("Mar 15, 2016"));
        } finally {
            for (final Integer mappingId : created) {
                mappings.deleteFinancialActivityAccount(mappingId, this.responseSpec, "resourceId");
            }
        }
    }

    @Test
    public void dataTableDatesComeOutAsArrays() {
        final String table = Utils.randomNameGenerator("dt_dates_", 5).toLowerCase();
        final String datatables = "/fineract-provider/api/v1/datatables";
        Utils.performServerPost(this.requestSpec, this.responseSpec, datatables + "?" + Utils.TENANT_IDENTIFIER,
                "{\"datatableName\":\"" + table + "\",\"apptableName\":\"m_office\",\"multiRow\":true,\"columns\":["
                        + "{\"name\":\"dday\",\"type\":\"Date\",\"mandatory\":false},"
                        + "{\"name\":\"dtime\",\"type\":\"DateTime\",\"mandatory\":false}]}",
                "resourceIdentifier");
        try {
            Utils.performServerPost(this.requestSpec, this.responseSpec, datatables + "/" + table + "/1?" + Utils.TENANT_IDENTIFIER,
                    "{\"locale\":\"en\",\"dateFormat\":\"dd MMMM yyyy HH:mm\",\"dday\":\"17 December 2026 00:00\","
                            + "\"dtime\":\"17 December 2026 10:15\"}",
                    "resourceId");
            // the plain (not genericResultSet) form is built by hand; DATETIME values were not valid JSON before
            final List<Map> rows = Utils.performServerGet(this.requestSpec, this.responseSpec,
                    datatables + "/" + table + "/1?" + Utils.TENANT_IDENTIFIER, "");
            assertEquals(1, rows.size());
            assertEquals(Arrays.asList(2026, 12, 17), rows.get(0).get("dday"));
            assertEquals(Arrays.asList(2026, 12, 17, 10, 15, 0, 0), rows.get(0).get("dtime"));
        } finally {
            // only an empty data table can be deleted
            Utils.performServerDelete(this.requestSpec, this.responseSpec, datatables + "/" + table + "/1?" + Utils.TENANT_IDENTIFIER,
                    "resourceId");
            Utils.performServerDelete(this.requestSpec, this.responseSpec, datatables + "/" + table + "?" + Utils.TENANT_IDENTIFIER,
                    "resourceIdentifier");
        }
    }

    @Test
    public void provisioningEntryDateMustNotBeAfterTheTenantsToday() {
        final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        final LocalDate later = today.plusDays(2);
        final ResponseSpecification badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
        final List<Map> errors = Utils.performServerPost(this.requestSpec, badRequest,
                "/fineract-provider/api/v1/provisioningentries?" + Utils.TENANT_IDENTIFIER,
                "{\"date\":\"" + later.getDayOfMonth() + " " + later.getMonth().getDisplayName(java.time.format.TextStyle.FULL,
                        java.util.Locale.ENGLISH) + " " + later.getYear()
                        + "\",\"dateFormat\":\"dd MMMM yyyy\",\"locale\":\"en\",\"createjournalentries\":false}",
                "errors");
        assertEquals(1, errors.size());
        assertEquals("validation.msg.provisioningcriteria.date.is.greater.than.date", errors.get(0).get("userMessageGlobalisationCode"));
        final List<Map> args = (List<Map>) errors.get(0).get("args");
        assertEquals(Arrays.asList(later.getYear(), later.getMonthValue(), later.getDayOfMonth()), args.get(0).get("value"));
        assertEquals(Arrays.asList(today.getYear(), today.getMonthValue(), today.getDayOfMonth()), args.get(1).get("value"));
    }

    private Integer createTeller(final String startDate, final String endDate) {
        final HashMap<String, Object> teller = new HashMap<>();
        teller.put("officeId", 1);
        teller.put("name", Utils.randomNameGenerator("Teller_", 6));
        teller.put("description", "teller");
        teller.put("startDate", startDate);
        if (endDate != null) {
            teller.put("endDate", endDate);
        }
        teller.put("status", 300);
        teller.put("dateFormat", "dd MMMM yyyy");
        teller.put("locale", "en");
        return Utils.performServerPost(this.requestSpec, this.responseSpec, TELLERS + "?" + Utils.TENANT_IDENTIFIER,
                new Gson().toJson(teller), "resourceId");
    }

    private Map updateTeller(final Integer tellerId, final String startDate, final String endDate) {
        final HashMap<String, Object> teller = new HashMap<>();
        teller.put("officeId", 1);
        teller.put("name", tellerField(tellerId, "name"));
        teller.put("startDate", startDate);
        if (endDate != null) {
            teller.put("endDate", endDate);
        }
        teller.put("status", 300);
        teller.put("dateFormat", "dd MMMM yyyy");
        teller.put("locale", "en");
        final Map changes = Utils.performServerPut(this.requestSpec, this.responseSpec,
                TELLERS + "/" + tellerId + "?" + Utils.TENANT_IDENTIFIER, new Gson().toJson(teller), "changes");
        return changes == null ? new HashMap() : changes;
    }

    private Object tellerField(final Integer tellerId, final String field) {
        return Utils.performServerGet(this.requestSpec, this.responseSpec, TELLERS + "/" + tellerId + "?" + Utils.TENANT_IDENTIFIER,
                field);
    }

    /** Maps the financial activity to a new asset account unless it already has one; records mappings it made. */
    private void mapCashAccount(final FinancialActivityAccountHelper mappings, final int activity, final List<Integer> created) {
        for (final Map existing : mappings.getAllFinancialActivityAccounts(this.responseSpec)) {
            if (Integer.valueOf(activity).equals(((Map) existing.get("financialActivityData")).get("id"))) { return; }
        }
        final Integer glAccountId = new AccountHelper(this.requestSpec, this.responseSpec).createAssetAccount().getAccountID();
        created.add((Integer) mappings.createFinancialActivityAccount(activity, glAccountId, this.responseSpec, "resourceId"));
    }

    private List<Integer> openingDate(final Integer officeId) {
        return Utils.performServerGet(this.requestSpec, this.responseSpec, OFFICES + "/" + officeId + "?" + Utils.TENANT_IDENTIFIER,
                "openingDate");
    }
}
