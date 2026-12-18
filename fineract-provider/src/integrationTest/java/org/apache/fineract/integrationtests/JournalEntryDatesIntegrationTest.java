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

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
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
 * Dates of manual journal entries, as clients see them: dates come out as {@code [year, month, day]}, the date filters
 * include both ends, and the future-date and closed-period rules give the same errors with the same arguments as under
 * Joda-Time, for new entries and for reversals.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class JournalEntryDatesIntegrationTest {

    private static final String JOURNAL_ENTRIES = "/fineract-provider/api/v1/journalentries";
    private static final ZoneId TENANT_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH);

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification forbidden;
    private Integer officeId;
    private Integer assetId;
    private Integer incomeId;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.forbidden = new ResponseSpecBuilder().expectStatusCode(403).build();
        this.officeId = new OfficeHelper(this.requestSpec, this.ok).createOffice("01 January 2015");
        this.assetId = glAccount(1);
        this.incomeId = glAccount(4);
    }

    @Test
    public void manualEntryDatesFiltersAndRules() {
        final String transactionId = entry("15 March 2016", this.ok, "transactionId");
        final List<Map> entries = byTransaction(transactionId);
        assertEquals(2, entries.size());
        final List<List<Integer>> today = Arrays.asList(ymd(LocalDate.now(ZoneOffset.UTC)), ymd(LocalDate.now(TENANT_ZONE)),
                ymd(LocalDate.now()));
        for (final Map entry : entries) {
            assertEquals(Arrays.asList(2016, 3, 15), entry.get("transactionDate"));
            assertTrue("createdDate " + entry.get("createdDate"), today.contains(entry.get("createdDate")));
            assertEquals(Boolean.TRUE, entry.get("manualEntry"));
        }

        // the date filters include both ends
        assertEquals(2, filtered("fromDate=15 March 2016&toDate=15 March 2016"));
        assertEquals(0, filtered("fromDate=16 March 2016"));
        assertEquals(0, filtered("toDate=14 March 2016"));
        assertEquals(2, filtered("fromDate=01 March 2016&toDate=31 March 2016"));

        // no entries in the future
        final LocalDate tomorrow = LocalDate.now(TENANT_ZONE).plusDays(2);
        Map error = firstError(entry(FORMAT.format(tomorrow), this.forbidden, "errors"));
        assertEquals("error.msg.glJournalEntry.invalid.future.date", error.get("userMessageGlobalisationCode"));
        assertEquals(tomorrow.toString(), arg(error, 0));

        // nothing on or before the last closure, neither a new entry nor a reversal
        Utils.performServerPost(this.requestSpec, this.ok, url("/fineract-provider/api/v1/glclosures"), json("officeId", this.officeId,
                "closingDate", "31 March 2016", "comments", "journal entry dates"), "resourceId");
        error = firstError(entry("31 March 2016", this.forbidden, "errors"));
        assertEquals("error.msg.glJournalEntry.invalid.accounting.closed", error.get("userMessageGlobalisationCode"));
        assertEquals("2016-03-31", arg(error, 0));
        error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, JOURNAL_ENTRIES + "/" + transactionId
                + "?command=reverse&" + Utils.TENANT_IDENTIFIER, new Gson().toJson(Collections.singletonMap("comments", "reverse")),
                "errors"));
        assertEquals("error.msg.glJournalEntry.invalid.accounting.closed", error.get("userMessageGlobalisationCode"));
        assertEquals("2016-03-31", arg(error, 0));

        // after the closure: allowed, and the reversal keeps the entry's date
        final String april = entry("01 April 2016", this.ok, "transactionId");
        final String reversal = Utils.performServerPost(this.requestSpec, this.ok, JOURNAL_ENTRIES + "/" + april + "?command=reverse&"
                + Utils.TENANT_IDENTIFIER, new Gson().toJson(Collections.singletonMap("comments", "reverse")), "transactionId");
        assertNotNull(reversal);
        for (final Map entry : byTransaction(reversal)) {
            assertEquals(Arrays.asList(2016, 4, 1), entry.get("transactionDate"));
        }
        for (final Map entry : byTransaction(april)) {
            assertEquals(Boolean.TRUE, entry.get("reversed"));
        }
        assertEquals(4, filtered("fromDate=01 April 2016&toDate=01 April 2016"));
    }

    private <T> T entry(final String date, final ResponseSpecification spec, final String attribute) {
        final Map credit = new HashMap();
        credit.put("glAccountId", this.incomeId);
        credit.put("amount", 100);
        final Map debit = new HashMap();
        debit.put("glAccountId", this.assetId);
        debit.put("amount", 100);
        return Utils.performServerPost(this.requestSpec, spec, url(JOURNAL_ENTRIES), json("officeId", this.officeId, "transactionDate",
                date, "currencyCode", "USD", "credits", Collections.singletonList(credit), "debits", Collections.singletonList(debit)),
                attribute);
    }

    private List<Map> byTransaction(final String transactionId) {
        return Utils.performServerGet(this.requestSpec, this.ok, JOURNAL_ENTRIES + "?transactionId=" + transactionId + "&"
                + Utils.TENANT_IDENTIFIER, "pageItems");
    }

    private int filtered(final String dates) {
        return Utils.performServerGet(this.requestSpec, this.ok, JOURNAL_ENTRIES + "?officeId=" + this.officeId + "&" + dates
                + "&dateFormat=dd MMMM yyyy&locale=en&" + Utils.TENANT_IDENTIFIER, "totalFilteredRecords");
    }

    private Integer glAccount(final int type) {
        final String code = Utils.randomNameGenerator("JED", 6);
        final Map account = new HashMap();
        account.put("name", code);
        account.put("glCode", code);
        account.put("type", type);
        account.put("usage", 1);
        account.put("manualEntriesAllowed", true);
        return Utils.performServerPost(this.requestSpec, this.ok, url("/fineract-provider/api/v1/glaccounts"), new Gson().toJson(account),
                "resourceId");
    }

    private static String url(final String path) {
        return path + "?" + Utils.TENANT_IDENTIFIER;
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
