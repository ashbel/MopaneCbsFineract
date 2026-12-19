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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.GlobalConfigurationHelper;
import org.apache.fineract.integrationtests.common.GroupHelper;
import org.apache.fineract.integrationtests.common.OfficeHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.loans.LoanApplicationTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanProductTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanTransactionHelper;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Meeting calendars: the dates and meeting time a calendar keeps, the meeting dates it generates, the checks on its
 * start date, and how a group loan's repayments follow the group's meeting when the meeting moves. Each test has an
 * office and group of its own, so no other test's holidays touch its dates; the "skip meetings on the first day of the
 * month" setting is shared, so it is set at the start of each test and put back after it. Dates are counted from the
 * tenant's today, because a calendar lists meeting dates from today on and refuses to move into the past.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class CalendarDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final String SKIP_FIRST_DAY = "skip-repayment-on-first-day-of-month";
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH);
    private static final int WEEKLY = 2;
    private static final int MONTHLY = 3;

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification badRequest;
    private ResponseSpecification forbidden;
    private LocalDate today;
    private Integer officeId;
    private Integer groupId;
    private Integer skipFirstDayId;
    private Boolean skipFirstDayWasEnabled;
    private Object skipFirstDayValue;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
        this.forbidden = new ResponseSpecBuilder().expectStatusCode(403).build();
        this.today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        this.officeId = new OfficeHelper(this.requestSpec, this.ok).createOffice("01 January 2020");
        this.groupId = Utils.performServerPost(this.requestSpec, this.ok, url("groups"),
                json(dates("officeId", this.officeId, "name", Utils.randomNameGenerator("CAL_GROUP_", 6), "active", true,
                        "activationDate", "01 June 2020")),
                "groupId");

        for (final Map config : (List<Map>) GlobalConfigurationHelper.getAllGlobalConfigurations(this.requestSpec, this.ok)) {
            if (SKIP_FIRST_DAY.equals(config.get("name"))) {
                this.skipFirstDayId = (Integer) config.get("id");
                this.skipFirstDayWasEnabled = (Boolean) config.get("enabled");
                this.skipFirstDayValue = config.get("value");
            }
        }
        skipFirstDay(false);
    }

    @After
    public void restore() {
        GlobalConfigurationHelper.updateValueForGlobalConfiguration(this.requestSpec, this.ok, this.skipFirstDayId.toString(),
                String.valueOf(this.skipFirstDayValue));
        skipFirstDay(this.skipFirstDayWasEnabled);
    }

    @Test
    public void keepsACalendarsDatesAndMeetingTime() {
        final LocalDate seed = this.today.minusDays(21);
        final LocalDate end = seed.plusDays(70);
        final Map body = weekly(seed);
        body.put("endDate", end.format(FORMAT));
        body.put("meetingtime", "10:30");
        body.put("timeFormat", "HH:mm");
        final Integer calendarId = createCalendar(body);

        final Map calendar = calendar(calendarId);
        assertEquals(date(seed), calendar.get("startDate"));
        assertEquals(date(end), calendar.get("endDate"));
        // the meeting time is written the way Gson wrote Joda's LocalTime: its milliseconds of the day
        assertEquals(37800000, ((Map) calendar.get("meetingTime")).get("iLocalMillis"));
        assertEquals("FREQ=WEEKLY;BYDAY=" + dayCode(seed.getDayOfWeek()), calendar.get("recurrence"));
        assertEquals("Weekly on " + seed.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH), calendar.get("humanReadable"));

        // the end date itself has no meeting
        final List<List<Integer>> meetings = new ArrayList<>();
        for (LocalDate meeting = seed; meeting.isBefore(end); meeting = meeting.plusDays(7)) {
            meetings.add(date(meeting));
        }
        assertEquals(meetings, calendar.get("recurringDates"));
        // from today on, today included
        assertEquals(meetings.subList(3, meetings.size()), calendar.get("nextTenRecurringDates"));
    }

    @Test
    public void movesAMeetingOnTheFirstOfTheMonthWhenSoSet() {
        final LocalDate seed = this.today.withDayOfMonth(1).minusMonths(3);
        final Map body = dates("title", "monthly", "typeId", 1, "repeating", true, "frequency", MONTHLY, "interval", 1, "startDate",
                seed.format(FORMAT));
        final Integer calendarId = createCalendar(body);
        final LocalDate firstFromToday = this.today.getDayOfMonth() == 1 ? this.today : this.today.withDayOfMonth(1).plusMonths(1);

        Map calendar = calendar(calendarId);
        assertEquals("Monthly on day 1", calendar.get("humanReadable"));
        assertEquals(Arrays.asList(date(seed), date(seed.plusMonths(1)), date(seed.plusMonths(2))),
                ((List) calendar.get("recurringDates")).subList(0, 3));
        assertEquals(date(firstFromToday), ((List) calendar.get("nextTenRecurringDates")).get(0));

        skipFirstDay(true);
        GlobalConfigurationHelper.updateValueForGlobalConfiguration(this.requestSpec, this.ok, this.skipFirstDayId.toString(), "14");
        calendar = calendar(calendarId);
        assertEquals(Arrays.asList(date(seed.plusDays(14)), date(seed.plusMonths(1).plusDays(14)), date(seed.plusMonths(2).plusDays(14))),
                ((List) calendar.get("recurringDates")).subList(0, 3));
        assertEquals(date(firstFromToday.plusDays(14)), ((List) calendar.get("nextTenRecurringDates")).get(0));
    }

    @Test
    public void refusesAStartDateBeforeTheGroupsActivation() {
        Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("groups/" + this.groupId + "/calendars"),
                json(weekly(LocalDate.of(2020, 5, 26))), "errors"));
        assertEquals("validation.msg.calendar.cannot.be.before.groups.activation.date", error.get("userMessageGlobalisationCode"));
        assertEquals("01 June 2020", argValue(error, 0));

        // the activation date is written in the request's own date format
        final Map body = weekly(LocalDate.of(2020, 5, 26));
        body.put("startDate", "26/05/2020");
        body.put("dateFormat", "dd/MM/yyyy");
        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("groups/" + this.groupId + "/calendars"),
                json(body), "errors"));
        assertEquals("01/06/2020", argValue(error, 0));
    }

    @Test
    public void movesAMeetingsStartDate() {
        final LocalDate seed = this.today.minusDays(21);
        final Integer calendarId = createCalendar(weekly(seed));

        // a new start date in the past is refused
        final LocalDate past = this.today.minusDays(1);
        final Map error = firstError(Utils.performServerPut(this.requestSpec, this.forbidden,
                url("groups/" + this.groupId + "/calendars/" + calendarId), json(weekly(past)), "errors"));
        assertEquals("error.msg.calendar.new.start.date.cannot.be.in.past", error.get("userMessageGlobalisationCode"));
        assertEquals(date(past), argValue(error, 0));
        assertEquals(date(seed), argValue(error, 1));

        final LocalDate newStart = this.today.plusDays(3);
        final Map body = weekly(newStart);
        body.put("endDate", newStart.plusDays(14).format(FORMAT));
        final Map changes = Utils.performServerPut(this.requestSpec, this.ok, url("groups/" + this.groupId + "/calendars/" + calendarId),
                json(body), "changes");
        assertEquals(newStart.format(FORMAT), changes.get("startDate"));
        assertEquals(newStart.plusDays(14).format(FORMAT), changes.get("endDate"));

        final Map calendar = calendar(calendarId);
        assertEquals(date(newStart), calendar.get("startDate"));
        assertEquals(date(newStart.plusDays(14)), calendar.get("endDate"));
        assertEquals(Arrays.asList(date(newStart), date(newStart.plusDays(7))), calendar.get("recurringDates"));
    }

    @Test
    public void movesAGroupLoansRepaymentsWithTheMeeting() {
        final LocalDate seed = this.today.minusDays(21);
        final Integer calendarId = createCalendar(weekly(seed));
        final Integer loanId = disburseGroupLoan(calendarId, seed);

        final List<List<Integer>> weekly = new ArrayList<>();
        for (int week = 1; week <= 6; week++) {
            weekly.add(date(seed.plusDays(7 * week)));
        }
        assertEquals(weekly, dueDates(loanId));

        // the meeting four weeks after the start moves two days on; it and the meetings after it move with it
        final LocalDate present = seed.plusDays(28);
        final LocalDate moved = seed.plusDays(30);
        final Map changes = Utils.performServerPut(this.requestSpec, this.ok, url("groups/" + this.groupId + "/calendars/" + calendarId),
                json(dates("reschedulebasedOnMeetingDates", true, "presentMeetingDate", present.format(FORMAT), "newMeetingDate",
                        moved.format(FORMAT))),
                "changes");
        assertEquals(moved.toString(), changes.get("startDate"));

        assertEquals(Arrays.asList(weekly.get(0), weekly.get(1), weekly.get(2), date(moved), date(moved.plusDays(7)), date(moved.plusDays(14))),
                dueDates(loanId));
        final Map calendar = calendar(calendarId);
        assertEquals(date(moved), calendar.get("startDate"));
        assertEquals("FREQ=WEEKLY;BYDAY=" + dayCode(moved.getDayOfWeek()), calendar.get("recurrence"));

        // the group's collection meetings: the new meeting is next, and the old calendar's meetings are still listed
        final Map collection = (Map) get("groups/" + this.groupId + "?associations=collectionMeetingCalendar").get(
                "collectionMeetingCalendar");
        assertEquals(date(moved), collection.get("recentEligibleMeetingDate"));
        assertEquals(date(moved), ((List) collection.get("nextTenRecurringDates")).get(0));
        final List recurring = (List) collection.get("recurringDates");
        for (int week = 0; week < 4; week++) {
            assertTrue(recurring.contains(date(seed.plusDays(7 * week))));
        }
    }

    private Integer disburseGroupLoan(final Integer calendarId, final LocalDate disbursedOn) {
        final LoanTransactionHelper loans = new LoanTransactionHelper(this.requestSpec, this.ok);
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 June 2020", this.officeId.toString());
        GroupHelper.associateClient(this.requestSpec, this.ok, this.groupId.toString(), clientId.toString());
        final Integer productId = loans.getLoanProductId(new LoanProductTestBuilder().withPrincipal("1200").withNumberOfRepayments("6")
                .withRepaymentAfterEvery("1").withRepaymentTypeAsWeek().withinterestRatePerPeriod("0")
                .withInterestRateFrequencyTypeAsMonths().withAmortizationTypeAsEqualPrincipalPayment().withInterestTypeAsFlat()
                .build(null));
        final String disbursed = disbursedOn.format(FORMAT);
        final Integer loanId = loans.getLoanId(new LoanApplicationTestBuilder().withPrincipal("1200").withLoanTermFrequency("6")
                .withLoanTermFrequencyAsWeeks().withNumberOfRepayments("6").withRepaymentEveryAfter("1")
                .withRepaymentFrequencyTypeAsWeeks().withInterestRatePerPeriod("0").withInterestTypeAsFlatBalance()
                .withAmortizationTypeAsEqualPrincipalPayments().withInterestCalculationPeriodTypeSameAsRepaymentPeriod()
                .withExpectedDisbursementDate(disbursed).withSubmittedOnDate(disbursed).withCalendarID(calendarId.toString())
                .withLoanType("jlg").build(clientId.toString(), this.groupId.toString(), productId.toString(), null));
        loans.approveLoan(disbursed, loanId);
        loans.disburseLoan(disbursed, loanId);
        return loanId;
    }

    private List<List<Integer>> dueDates(final Integer loanId) {
        final List<Map> periods = (List<Map>) ((Map) get("loans/" + loanId + "?associations=repaymentSchedule").get("repaymentSchedule"))
                .get("periods");
        final List<List<Integer>> dueDates = new ArrayList<>();
        for (final Map period : periods) {
            if (period.get("period") != null) {
                dueDates.add((List<Integer>) period.get("dueDate"));
            }
        }
        return dueDates;
    }

    private Map weekly(final LocalDate startDate) {
        return dates("title", "weekly", "typeId", 1, "repeating", true, "frequency", WEEKLY, "interval", 1, "repeatsOnDay",
                startDate.getDayOfWeek().getValue(), "startDate", startDate.format(FORMAT));
    }

    private Integer createCalendar(final Map body) {
        return Utils.performServerPost(this.requestSpec, this.ok, url("groups/" + this.groupId + "/calendars"), json(body), "resourceId");
    }

    private Map calendar(final Integer calendarId) {
        return get("groups/" + this.groupId + "/calendars/" + calendarId);
    }

    private void skipFirstDay(final Boolean enabled) {
        GlobalConfigurationHelper.updateEnabledFlagForGlobalConfiguration(this.requestSpec, this.ok, this.skipFirstDayId.toString(),
                enabled);
    }

    private static String dayCode(final DayOfWeek day) {
        return day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).substring(0, 2).toUpperCase(Locale.ENGLISH);
    }

    private static Map dates(final Object... namesAndValues) {
        final Map values = new HashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        values.put("dateFormat", "dd MMMM yyyy");
        values.put("locale", "en");
        return values;
    }

    private Map get(final String path) {
        return Utils.performServerGet(this.requestSpec, this.ok, url(path), "");
    }

    private static List<Integer> date(final LocalDate date) {
        return Arrays.asList(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }

    private static String json(final Map map) {
        return new Gson().toJson(map);
    }

    private static String url(final String path) {
        return API + path + (path.contains("?") ? "&" : "?") + Utils.TENANT_IDENTIFIER;
    }

    private static Map firstError(final Object errors) {
        return (Map) ((List) errors).get(0);
    }

    private static Object argValue(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }
}
