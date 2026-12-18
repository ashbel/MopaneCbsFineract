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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.OfficeHelper;
import org.apache.fineract.integrationtests.common.SchedulerJobHelper;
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
 * cashiers, data tables, provisioning entries, SMS and email campaigns, report mailing jobs the audit columns of JPA entities and the command audit trail. Dates must still come out as {@code [year, month, day]} and timestamps
 * as epoch milliseconds, exactly as before.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class MigratedModuleDatesIntegrationTest {

    private static final String OFFICES = "/fineract-provider/api/v1/offices";
    private static final String TELLERS = "/fineract-provider/api/v1/tellers";
    private static final int CASH_AT_MAINVAULT = 101;
    private static final int CASH_AT_TELLER = 102;
    private static final String SMS_CAMPAIGNS = "/fineract-provider/api/v1/smscampaigns";
    private static final String EMAIL_CAMPAIGNS = "/fineract-provider/api/v1/email/campaign";
    private static final String MAILING_JOBS = "/fineract-provider/api/v1/reportmailingjobs";
    private static final ZoneId TENANT_ZONE = ZoneId.of("Asia/Kolkata");
    private static final long DAY_MILLIS = 24L * 60 * 60 * 1000;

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

    /**
     * Notes are one of the entities whose audit columns the JPA listener fills in (AbstractAuditableCustom). The
     * timestamps must stay real instants in epoch milliseconds, and an update must move only the modified time.
     */
    @Test
    public void auditTimestampsAreFilledInOnCreateAndUpdate() throws InterruptedException {
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.responseSpec);
        final String notes = "/fineract-provider/api/v1/clients/" + clientId + "/notes";
        final long before = System.currentTimeMillis();
        final Integer noteId = Utils.performServerPost(this.requestSpec, this.responseSpec, notes + "?" + Utils.TENANT_IDENTIFIER,
                "{\"note\":\"audit create\"}", "resourceId");
        final Map created = Utils.performServerGet(this.requestSpec, this.responseSpec,
                notes + "/" + noteId + "?" + Utils.TENANT_IDENTIFIER, "");
        final long createdOn = ((Number) created.get("createdOn")).longValue();
        assertEquals(createdOn, ((Number) created.get("updatedOn")).longValue());
        assertEquals("mifos", created.get("createdByUsername"));
        assertEquals("mifos", created.get("updatedByUsername"));
        // MySQL keeps whole seconds; allow for that and for clock drift between test and server
        assertTrue("createdOn " + createdOn + " not near " + before, Math.abs(createdOn - before) < 10 * 60 * 1000L);

        Thread.sleep(1100);
        Utils.performServerPut(this.requestSpec, this.responseSpec, notes + "/" + noteId + "?" + Utils.TENANT_IDENTIFIER,
                "{\"note\":\"audit update\"}", "changes");
        final Map updated = Utils.performServerGet(this.requestSpec, this.responseSpec,
                notes + "/" + noteId + "?" + Utils.TENANT_IDENTIFIER, "");
        assertEquals(createdOn, ((Number) updated.get("createdOn")).longValue());
        final long updatedOn = ((Number) updated.get("updatedOn")).longValue();
        assertTrue("updatedOn " + updatedOn + " should be after " + createdOn, updatedOn >= createdOn + 1000);

        // the audit trail records the same commands, with epoch-millisecond timestamps
        final Map audits = Utils.performServerGet(this.requestSpec, this.responseSpec,
                "/fineract-provider/api/v1/audits?paged=true&orderBy=id&sortOrder=ASC&clientId=" + clientId + "&"
                        + Utils.TENANT_IDENTIFIER, "");
        final List<Map> entries = (List<Map>) audits.get("pageItems");
        Map noteAudit = null;
        for (final Map entry : entries) {
            if ("CLIENTNOTE".equals(entry.get("entityName")) && "UPDATE".equals(entry.get("actionName"))) {
                noteAudit = entry;
            }
        }
        assertTrue("no note update in " + entries, noteAudit != null);
        assertEquals("mifos", noteAudit.get("maker"));
        assertEquals("processed", noteAudit.get("processingResult"));
        assertNull(noteAudit.get("checkedOnDate"));
        final long madeOn = ((Number) noteAudit.get("madeOnDate")).longValue();
        assertTrue("madeOnDate " + madeOn + " not near " + updatedOn, Math.abs(madeOn - updatedOn) < 5000);

        final Map one = Utils.performServerGet(this.requestSpec, this.responseSpec,
                "/fineract-provider/api/v1/audits/" + noteAudit.get("id") + "?" + Utils.TENANT_IDENTIFIER, "");
        assertEquals(noteAudit.get("madeOnDate"), one.get("madeOnDate"));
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

    @Test
    public void scheduledSmsCampaignDates() {
        final LocalDate today = LocalDate.now(TENANT_ZONE);
        final LocalDate later = today.plusDays(3);
        final List<Integer> campaigns = new ArrayList<>();
        try {
            // a one-digit hour against "HH", which Joda accepted
            final Integer future = createSmsCampaign(day(later) + " 9:05:07");
            campaigns.add(future);
            activate(SMS_CAMPAIGNS, future, today);
            final Map campaign = Utils.performServerGet(this.requestSpec, this.responseSpec,
                    SMS_CAMPAIGNS + "/" + future + "?" + Utils.TENANT_IDENTIFIER, "");
            assertTrue(campaign.get("recurrenceStartDate") instanceof Long);
            // a start in the future is the first time it fires
            assertEquals(campaign.get("recurrenceStartDate"), campaign.get("nextTriggerDate"));
            final Map timeline = (Map) campaign.get("smsCampaignTimeLine");
            assertEquals(dateArray(today), timeline.get("submittedOnDate"));
            assertEquals(dateArray(today), timeline.get("activatedOnDate"));

            // started earlier today: it next fires tomorrow at the same time
            final Integer earlier = createSmsCampaign(day(today) + " 0:00:01");
            campaigns.add(earlier);
            activate(SMS_CAMPAIGNS, earlier, today);
            final Map started = Utils.performServerGet(this.requestSpec, this.responseSpec,
                    SMS_CAMPAIGNS + "/" + earlier + "?" + Utils.TENANT_IDENTIFIER, "");
            assertEquals(DAY_MILLIS, (Long) started.get("nextTriggerDate") - (Long) started.get("recurrenceStartDate"));

            // the date is echoed back in the request's own format, zero-padded as Joda printed it
            final LocalDate fifth = today.withDayOfMonth(5);
            final List<Map> alreadyActive = actionErrors(SMS_CAMPAIGNS, future, "activate", "activationDate", fifth);
            assertEquals("error.msg.campaign.already.active", alreadyActive.get(0).get("userMessageGlobalisationCode"));
            assertEquals("05 " + monthName(fifth) + " " + fifth.getYear(), ((List<Map>) alreadyActive.get(0).get("args")).get(0).get("value"));

            close(SMS_CAMPAIGNS, future, today);
            final List<Map> reactivateLater = actionErrors(SMS_CAMPAIGNS, future, "reactivate", "activationDate", later);
            assertEquals("error.msg.campaign.activationDate.in.the.future", reactivateLater.get(0).get("userMessageGlobalisationCode"));
            assertEquals(dateArray(later), ((List<Map>) reactivateLater.get(0).get("args")).get(0).get("value"));

            final ResponseSpecification forbidden = new ResponseSpecBuilder().expectStatusCode(403).build();
            final List<Map> past = Utils.performServerPost(this.requestSpec, forbidden, SMS_CAMPAIGNS + "?" + Utils.TENANT_IDENTIFIER,
                    smsCampaignJson(day(today.minusDays(2)) + " 10:00:00"), "errors");
            assertEquals("error.msg.campaign.recurrenceStartDate.in.the.past", past.get(0).get("userMessageGlobalisationCode"));
            assertEquals(dateArray(today.minusDays(2)), ((List<Map>) past.get(0).get("args")).get(0).get("value"));
        } finally {
            for (final Integer campaign : campaigns) {
                deleteCampaign(SMS_CAMPAIGNS, campaign, today);
            }
        }
    }

    @Test
    public void scheduledEmailCampaignDates() {
        final LocalDate today = LocalDate.now(TENANT_ZONE);
        final LocalDate later = today.plusDays(3);
        final HashMap<String, Object> update = emailCampaignFields(day(later) + " 9:05:07");
        final Integer campaignId = Utils.performServerPost(this.requestSpec, this.responseSpec,
                EMAIL_CAMPAIGNS + "?" + Utils.TENANT_IDENTIFIER, emailCampaignJson(update), "resourceId");
        try {
            final String url = EMAIL_CAMPAIGNS + "/" + campaignId + "?" + Utils.TENANT_IDENTIFIER;
            final Long typed = Utils.performServerGet(this.requestSpec, this.responseSpec, url, "recurrenceStartDate");

            // a new start time on the same day is not a change, as before; a new day is
            update.put("recurrenceStartDate", day(later) + " 10:00:00");
            assertTrue(((Map) Utils.performServerPut(this.requestSpec, this.responseSpec, url, new Gson().toJson(update), "changes"))
                    .isEmpty());
            update.put("recurrenceStartDate", day(later.plusDays(1)) + " 9:05:07");
            final Map changes = Utils.performServerPut(this.requestSpec, this.responseSpec, url, new Gson().toJson(update), "changes");
            assertEquals(day(later.plusDays(1)) + " 9:05:07", changes.get("recurrenceStartDate"));
            final Long moved = Utils.performServerGet(this.requestSpec, this.responseSpec, url, "recurrenceStartDate");
            assertEquals(DAY_MILLIS, moved - typed);

            activate(EMAIL_CAMPAIGNS, campaignId, today);
            final Map campaign = Utils.performServerGet(this.requestSpec, this.responseSpec, url, "");
            assertEquals(moved, campaign.get("nextTriggerDate"));
            final Map timeline = (Map) campaign.get("emailCampaignTimeLine");
            assertEquals(dateArray(today), timeline.get("submittedOnDate"));
            assertEquals(dateArray(today), timeline.get("activatedOnDate"));
        } finally {
            deleteCampaign(EMAIL_CAMPAIGNS, campaignId, today);
        }
    }

    @Test
    public void reportMailingJobDates() throws InterruptedException {
        final LocalDate today = LocalDate.now(TENANT_ZONE);
        final LocalDate monday = today.plusDays(3).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        final List<Integer> jobs = new ArrayList<>();
        try {
            final Integer weekly = createMailingJob(day(today.plusDays(3)) + " 9:05:07", "FREQ=WEEKLY;BYDAY=SA");
            jobs.add(weekly);
            final String url = MAILING_JOBS + "/" + weekly + "?" + Utils.TENANT_IDENTIFIER;
            Map job = Utils.performServerGet(this.requestSpec, this.responseSpec, url, "");
            assertEquals(job.get("startDateTime"), job.get("nextRunDateTime"));
            assertEquals(3, ((List) ((Map) job.get("timeline")).get("createdOnDate")).size());

            // moved to a Monday: the next Saturday after it, at the new time
            final String newStart = day(monday) + " 7:08:09";
            assertEquals(newStart, ((Map) Utils.performServerPut(this.requestSpec, this.responseSpec, url, mailingJobStart(newStart),
                    "changes")).get("startDateTime"));
            job = Utils.performServerGet(this.requestSpec, this.responseSpec, url, "");
            assertEquals(5 * DAY_MILLIS, (Long) job.get("nextRunDateTime") - (Long) job.get("startDateTime"));
            Utils.performServerPut(this.requestSpec, this.responseSpec, url, "{\"recurrence\":\"FREQ=WEEKLY;BYDAY=MO\"}", "changes");
            job = Utils.performServerGet(this.requestSpec, this.responseSpec, url, "");
            assertEquals(7 * DAY_MILLIS, (Long) job.get("nextRunDateTime") - (Long) job.get("startDateTime"));
            assertTrue(((Map) Utils.performServerPut(this.requestSpec, this.responseSpec, url, mailingJobStart(newStart), "changes"))
                    .isEmpty());

            // due since yesterday: the run records when it was due and when it next is
            final Integer daily = createMailingJob(day(today.minusDays(1)) + " 1:00:00", "FREQ=DAILY");
            jobs.add(daily);
            final Integer once = createMailingJob(day(today.minusDays(1)) + " 2:05:09", null);
            jobs.add(once);
            new SchedulerJobHelper(this.requestSpec, this.responseSpec).executeJob("Execute Report Mailing Jobs");
            final Map dailyRun = Utils.performServerGet(this.requestSpec, this.responseSpec,
                    MAILING_JOBS + "/" + daily + "?" + Utils.TENANT_IDENTIFIER, "");
            assertEquals(1, dailyRun.get("numberOfRuns"));
            assertEquals(dailyRun.get("startDateTime"), dailyRun.get("previousRunDateTime"));
            assertEquals(DAY_MILLIS, (Long) dailyRun.get("nextRunDateTime") - (Long) dailyRun.get("startDateTime"));
            final Map onceRun = Utils.performServerGet(this.requestSpec, this.responseSpec,
                    MAILING_JOBS + "/" + once + "?" + Utils.TENANT_IDENTIFIER, "");
            assertEquals(1, onceRun.get("numberOfRuns"));
            assertEquals(onceRun.get("startDateTime"), onceRun.get("previousRunDateTime"));
            assertNull(onceRun.get("nextRunDateTime"));
            assertEquals(Boolean.FALSE, onceRun.get("isActive"));
            final List<Map> history = Utils.performServerGet(this.requestSpec, this.responseSpec,
                    "/fineract-provider/api/v1/reportmailingjobrunhistory?reportMailingJobId=" + once + "&" + Utils.TENANT_IDENTIFIER,
                    "pageItems");
            assertEquals(1, history.size());
            final Long ranFrom = (Long) history.get(0).get("startDateTime");
            final Long ranTo = (Long) history.get(0).get("endDateTime");
            assertTrue(ranFrom + " to " + ranTo, ranFrom > (Long) onceRun.get("startDateTime") && ranTo >= ranFrom);

            final ResponseSpecification badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
            final List<Map> errors = Utils.performServerPost(this.requestSpec, badRequest, MAILING_JOBS + "?" + Utils.TENANT_IDENTIFIER,
                    mailingJobJson("32 " + monthName(today) + " " + today.getYear() + " 01:00:00", null), "errors");
            assertEquals("validation.msg.reportmailingjobs.dateFormat.invalid.date.format", errors.get(0).get("userMessageGlobalisationCode"));
        } finally {
            for (final Integer job : jobs) {
                Utils.performServerDelete(this.requestSpec, this.responseSpec, MAILING_JOBS + "/" + job + "?" + Utils.TENANT_IDENTIFIER,
                        "resourceId");
            }
        }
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

    private Integer createSmsCampaign(final String recurrenceStart) {
        return Utils.performServerPost(this.requestSpec, this.responseSpec, SMS_CAMPAIGNS + "?" + Utils.TENANT_IDENTIFIER,
                smsCampaignJson(recurrenceStart), "resourceId");
    }

    private String smsCampaignJson(final String recurrenceStart) {
        final HashMap<String, Object> campaign = new HashMap<>();
        campaign.put("campaignName", Utils.randomNameGenerator("Campaign_", 6));
        campaign.put("campaignType", 1);
        campaign.put("triggerType", 2);
        campaign.put("providerId", 1);
        campaign.put("runReportId", activeClientsReportId());
        final HashMap<String, Object> params = new HashMap<>();
        params.put("officeId", "1");
        params.put("loanOfficerId", "1");
        params.put("reportName", "Active Clients");
        campaign.put("paramValue", params);
        campaign.put("message", "Dates test");
        campaign.put("recurrenceStartDate", recurrenceStart);
        campaign.put("frequency", 1);
        campaign.put("interval", "1");
        campaign.put("dateTimeFormat", "dd MMMM yyyy HH:mm:ss");
        campaign.put("dateFormat", "dd MMMM yyyy");
        campaign.put("locale", "en");
        return new Gson().toJson(campaign);
    }

    private HashMap<String, Object> emailCampaignFields(final String recurrenceStart) {
        final HashMap<String, Object> campaign = new HashMap<>();
        campaign.put("campaignName", "Dates test " + Utils.randomNameGenerator("", 6));
        campaign.put("campaignType", 2);
        campaign.put("businessRuleId", activeClientsReportId());
        campaign.put("paramValue", "{\"officeId\":\"1\"}");
        campaign.put("emailMessage", "Dates test");
        campaign.put("recurrence", "FREQ=DAILY");
        campaign.put("recurrenceStartDate", recurrenceStart);
        campaign.put("dateFormat", "dd MMMM yyyy HH:mm:ss");
        campaign.put("locale", "en");
        return campaign;
    }

    private static String emailCampaignJson(final Map<String, Object> fields) {
        final HashMap<String, Object> campaign = new HashMap<>(fields);
        campaign.put("emailSubject", "Dates test");
        campaign.put("stretchyReportId", 1);
        campaign.put("stretchyReportParamMap", "{}");
        campaign.put("emailAttachmentFileFormatId", 3);
        return new Gson().toJson(campaign);
    }

    private Integer activeClientsReportId() {
        final List<Map> reports = Utils.performServerGet(this.requestSpec, this.responseSpec,
                SMS_CAMPAIGNS + "/template?" + Utils.TENANT_IDENTIFIER, "businessRulesOptions");
        for (final Map report : reports) {
            if ("Active Clients".equals(report.get("reportName"))) { return (Integer) report.get("reportId"); }
        }
        throw new AssertionError("no Active Clients report");
    }

    private void activate(final String campaigns, final Integer campaignId, final LocalDate date) {
        Utils.performServerPost(this.requestSpec, this.responseSpec,
                campaigns + "/" + campaignId + "?command=activate&" + Utils.TENANT_IDENTIFIER, actionJson("activationDate", date),
                "resourceId");
    }

    private void close(final String campaigns, final Integer campaignId, final LocalDate date) {
        Utils.performServerPost(this.requestSpec, this.responseSpec,
                campaigns + "/" + campaignId + "?command=close&" + Utils.TENANT_IDENTIFIER, actionJson("closureDate", date), "resourceId");
    }

    private List<Map> actionErrors(final String campaigns, final Integer campaignId, final String command, final String field,
            final LocalDate date) {
        final ResponseSpecification badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
        return Utils.performServerPost(this.requestSpec, badRequest,
                campaigns + "/" + campaignId + "?command=" + command + "&" + Utils.TENANT_IDENTIFIER, actionJson(field, date), "errors");
    }

    /** Closes the campaign if it is open, then deletes it. */
    private void deleteCampaign(final String campaigns, final Integer campaignId, final LocalDate today) {
        final Map status = Utils.performServerGet(this.requestSpec, this.responseSpec,
                campaigns + "/" + campaignId + "?" + Utils.TENANT_IDENTIFIER, "campaignStatus");
        if (status == null || !String.valueOf(status.get("code")).toLowerCase(Locale.ENGLISH).contains("closed")) {
            close(campaigns, campaignId, today);
        }
        Utils.performServerDelete(this.requestSpec, this.responseSpec, campaigns + "/" + campaignId + "?" + Utils.TENANT_IDENTIFIER,
                "resourceId");
    }

    private static String actionJson(final String field, final LocalDate date) {
        return "{\"" + field + "\":\"" + day(date) + "\",\"dateFormat\":\"dd MMMM yyyy\",\"locale\":\"en\"}";
    }

    private Integer createMailingJob(final String start, final String recurrence) {
        return Utils.performServerPost(this.requestSpec, this.responseSpec, MAILING_JOBS + "?" + Utils.TENANT_IDENTIFIER,
                mailingJobJson(start, recurrence), "resourceId");
    }

    private static String mailingJobJson(final String start, final String recurrence) {
        final HashMap<String, Object> job = new HashMap<>();
        job.put("name", Utils.randomNameGenerator("Dates_", 8));
        job.put("description", "Dates test");
        job.put("startDateTime", start);
        if (recurrence != null) {
            job.put("recurrence", recurrence);
        }
        job.put("emailRecipients", "dates.test@example.com");
        job.put("emailSubject", "Dates test");
        job.put("emailMessage", "Dates test");
        job.put("emailAttachmentFileFormatId", 3);
        job.put("stretchyReportId", 1);
        job.put("stretchyReportParamMap", "{\"R_officeId\":\"1\"}");
        job.put("isActive", true);
        job.put("dateFormat", "dd MMMM yyyy HH:mm:ss");
        job.put("locale", "en");
        return new Gson().toJson(job);
    }

    private static String mailingJobStart(final String start) {
        return "{\"startDateTime\":\"" + start + "\",\"dateFormat\":\"dd MMMM yyyy HH:mm:ss\",\"locale\":\"en\"}";
    }

    /** A date as typed in a request: one-digit days, as Joda accepted against "dd". */
    private static String day(final LocalDate date) {
        return date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH));
    }

    private static String monthName(final LocalDate date) {
        return date.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH));
    }

    private static List<Integer> dateArray(final LocalDate date) {
        return Arrays.asList(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }

    private List<Integer> openingDate(final Integer officeId) {
        return Utils.performServerGet(this.requestSpec, this.responseSpec, OFFICES + "/" + officeId + "?" + Utils.TENANT_IDENTIFIER,
                "openingDate");
    }
}
