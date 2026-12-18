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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.GlobalConfigurationHelper;
import org.apache.fineract.integrationtests.common.OfficeHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.WorkingDaysHelper;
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
 * Holidays and working days: the dates a holiday keeps and the checks on them, and how a loan's repayments move off a
 * holiday or a non-working day. Each test has an office of its own, so its holidays touch no other test's loans; the
 * working days and the "reschedule repayments on holidays" setting are shared, and are put back after each test.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class HolidayDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final String RESCHEDULE_ON_HOLIDAYS = "reschedule-repayments-on-holidays";
    private static final String ALL_DAYS = "FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,TU,WE,TH,FR,SA,SU";
    private static final String WEEKDAYS = "FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,TU,WE,TH,FR";
    private static final int RESCHEDULE_TO_NEXT_REPAYMENT_DATE = 1;
    private static final int RESCHEDULE_TO_SPECIFIC_DATE = 2;
    private static final int MOVE_TO_NEXT_WORKING_DAY = 2;
    private static final int MOVE_TO_PREVIOUS_WORKING_DAY = 4;

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification badRequest;
    private ResponseSpecification forbidden;
    private Integer officeId;
    private Map originalWorkingDays;
    private Integer rescheduleOnHolidaysId;
    private Boolean rescheduleOnHolidaysWasEnabled;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
        this.forbidden = new ResponseSpecBuilder().expectStatusCode(403).build();
        this.officeId = new OfficeHelper(this.requestSpec, this.ok).createOffice("01 January 2017");

        this.originalWorkingDays = WorkingDaysHelper.getAllWorkingDays(this.requestSpec, this.ok);
        for (final Map config : (List<Map>) GlobalConfigurationHelper.getAllGlobalConfigurations(this.requestSpec, this.ok)) {
            if (RESCHEDULE_ON_HOLIDAYS.equals(config.get("name"))) {
                this.rescheduleOnHolidaysId = (Integer) config.get("id");
                this.rescheduleOnHolidaysWasEnabled = (Boolean) config.get("enabled");
            }
        }
        rescheduleOnHolidays(true);
        workingDays(ALL_DAYS, MOVE_TO_NEXT_WORKING_DAY);
    }

    @After
    public void restore() {
        rescheduleOnHolidays(this.rescheduleOnHolidaysWasEnabled);
        workingDays((String) this.originalWorkingDays.get("recurrence"),
                (Integer) ((Map) this.originalWorkingDays.get("repaymentRescheduleType")).get("id"));
    }

    @Test
    public void keepsAHolidaysDates() {
        final Integer holidayId = createHoliday("30 April 2018", "02 May 2018", RESCHEDULE_TO_SPECIFIC_DATE, "04 May 2018");

        final Map holiday = get("holidays/" + holidayId);
        assertEquals(date(2018, 4, 30), holiday.get("fromDate"));
        assertEquals(date(2018, 5, 2), holiday.get("toDate"));
        assertEquals(date(2018, 5, 4), holiday.get("repaymentsRescheduledTo"));

        // listed by office within a date range
        final List<Map> listed = Utils.performServerGet(this.requestSpec, this.ok,
                url("holidays?officeId=" + this.officeId + "&fromDate=01 April 2018&toDate=31 May 2018&dateFormat=dd MMMM yyyy&locale=en"),
                "");
        assertEquals(1, listed.size());
        assertEquals(holidayId, listed.get(0).get("id"));
        assertEquals(date(2018, 4, 30), listed.get(0).get("fromDate"));
        assertEquals(0, ((List) Utils.performServerGet(this.requestSpec, this.ok,
                url("holidays?officeId=" + this.officeId + "&fromDate=01 June 2018&dateFormat=dd MMMM yyyy&locale=en"), "")).size());
    }

    @Test
    public void updatesAPendingHolidaysDates() {
        final Integer holidayId = createHoliday("30 April 2018", "02 May 2018", RESCHEDULE_TO_SPECIFIC_DATE, "04 May 2018");

        final Map changes = Utils.performServerPut(this.requestSpec, this.ok, url("holidays/" + holidayId),
                json(dates("toDate", "03 May 2018", "repaymentsRescheduledTo", "07 May 2018")), "changes");
        assertEquals("03 May 2018", changes.get("toDate"));
        assertEquals("07 May 2018", changes.get("repaymentsRescheduledTo"));
        final Map holiday = get("holidays/" + holidayId);
        assertEquals(date(2018, 5, 3), holiday.get("toDate"));
        assertEquals(date(2018, 5, 7), holiday.get("repaymentsRescheduledTo"));

        // an active holiday's dates stay as they are
        activate(holidayId);
        final Map error = firstError(Utils.performServerPut(this.requestSpec, this.badRequest, url("holidays/" + holidayId),
                json(dates("toDate", "04 May 2018")), "errors"));
        assertEquals("validation.msg.holiday.update.toDate.cannot.edit.holiday.in.active.state", error.get("userMessageGlobalisationCode"));
    }

    @Test
    public void checksAHolidaysDates() {
        assertHolidayRefused("02 May 2018", "30 April 2018", "04 May 2018", "error.msg.holiday.to.date.cannot.be.before.from.date",
                "2018-05-02", "2018-04-30");
        assertHolidayRefused("30 April 2018", "02 May 2018", "01 May 2018",
                "error.msg.holiday.repayments.rescheduled.date.should.be.before.from.date.or.after.to.date", "2018-05-01");
        assertHolidayRefused("30 April 2018", "02 May 2018", "10 May 2018", "error.msg.holiday.repayments.rescheduled.to.must.be.within.range",
                "2018-04-30", "2018-05-02", "2018-05-10");
        workingDays(WEEKDAYS, MOVE_TO_NEXT_WORKING_DAY);
        assertHolidayRefused("30 April 2018", "02 May 2018", "05 May 2018",
                "error.msg.holiday.repayments.rescheduled.date.should.not.fall.on.non.working.day", "2018-05-05");
    }

    @Test
    public void movesARepaymentOnAHolidayToTheGivenDate() {
        activate(createHoliday("30 April 2018", "02 May 2018", RESCHEDULE_TO_SPECIFIC_DATE, "04 May 2018"));

        assertEquals(Arrays.asList(date(2018, 4, 1), date(2018, 5, 4), date(2018, 6, 1)), dueDates(applyForLoan("01 March 2018")));
    }

    @Test
    public void movesARepaymentOnAHolidayToTheNextRepaymentDate() {
        activate(createHoliday("30 April 2018", "02 May 2018", RESCHEDULE_TO_NEXT_REPAYMENT_DATE, null));

        // the repayment due on the holiday moves to the next repayment's date, and those after it move along by a period
        assertEquals(Arrays.asList(date(2018, 4, 1), date(2018, 6, 1), date(2018, 7, 1)), dueDates(applyForLoan("01 March 2018")));
    }

    @Test
    public void leavesRepaymentsWhereTheyAreWhileAHolidayIsPending() {
        createHoliday("30 April 2018", "02 May 2018", RESCHEDULE_TO_SPECIFIC_DATE, "04 May 2018");

        assertEquals(Arrays.asList(date(2018, 4, 1), date(2018, 5, 1), date(2018, 6, 1)), dueDates(applyForLoan("01 March 2018")));
    }

    @Test
    public void refusesADisbursementOnAHoliday() {
        activate(createHoliday("28 February 2018", "02 March 2018", RESCHEDULE_TO_SPECIFIC_DATE, "05 March 2018"));

        final Map error = firstError(new LoanTransactionHelper(this.requestSpec, this.forbidden).getLoanError(loanJson("01 March 2018"),
                "errors"));
        assertEquals("error.msg.loan.application.disbursement.date.on.holiday", error.get("userMessageGlobalisationCode"));
    }

    @Test
    public void movesARepaymentOnANonWorkingDay() {
        // 01 April 2018 is a Sunday
        workingDays(WEEKDAYS, MOVE_TO_NEXT_WORKING_DAY);
        assertEquals(Arrays.asList(date(2018, 4, 2), date(2018, 5, 1), date(2018, 6, 1)), dueDates(applyForLoan("01 March 2018")));

        workingDays(WEEKDAYS, MOVE_TO_PREVIOUS_WORKING_DAY);
        assertEquals(Arrays.asList(date(2018, 3, 30), date(2018, 5, 1), date(2018, 6, 1)), dueDates(applyForLoan("01 March 2018")));
    }

    private void assertHolidayRefused(final String fromDate, final String toDate, final String rescheduledTo, final String code,
            final Object... args) {
        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, url("holidays"),
                json(holiday(fromDate, toDate, RESCHEDULE_TO_SPECIFIC_DATE, rescheduledTo)), "errors"));
        assertEquals(code, error.get("userMessageGlobalisationCode"));
        final List<Object> values = new ArrayList<>();
        for (final Map arg : (List<Map>) error.get("args")) {
            values.add(arg.get("value"));
        }
        assertEquals(Arrays.asList(args), values);
    }

    private Integer createHoliday(final String fromDate, final String toDate, final int reschedulingType, final String rescheduledTo) {
        return Utils.performServerPost(this.requestSpec, this.ok, url("holidays"),
                json(holiday(fromDate, toDate, reschedulingType, rescheduledTo)), "resourceId");
    }

    private Map holiday(final String fromDate, final String toDate, final int reschedulingType, final String rescheduledTo) {
        final Map holiday = dates("fromDate", fromDate, "toDate", toDate);
        if (rescheduledTo != null) {
            holiday.put("repaymentsRescheduledTo", rescheduledTo);
        }
        holiday.put("reschedulingType", reschedulingType);
        holiday.put("name", Utils.randomNameGenerator("HOLIDAY_", 8));
        final Map office = new HashMap<>();
        office.put("officeId", this.officeId);
        holiday.put("offices", Arrays.asList(office));
        return holiday;
    }

    private void activate(final Integer holidayId) {
        Utils.performServerPost(this.requestSpec, this.ok, url("holidays/" + holidayId + "?command=activate"), "{}", "resourceId");
    }

    /** A three-month loan of 3000 at no interest, paid monthly, in this test's office. */
    private Integer applyForLoan(final String disbursementDate) {
        return new LoanTransactionHelper(this.requestSpec, this.ok).getLoanId(loanJson(disbursementDate));
    }

    private String loanJson(final String disbursementDate) {
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2018", this.officeId.toString());
        final Integer productId = new LoanTransactionHelper(this.requestSpec, this.ok).getLoanProductId(new LoanProductTestBuilder()
                .withPrincipal("3000").withNumberOfRepayments("3").withRepaymentAfterEvery("1").withRepaymentTypeAsMonth()
                .withinterestRatePerPeriod("0").withInterestRateFrequencyTypeAsMonths().withAmortizationTypeAsEqualPrincipalPayment()
                .withInterestTypeAsFlat().build(null));
        return new LoanApplicationTestBuilder().withPrincipal("3000").withLoanTermFrequency("3").withLoanTermFrequencyAsMonths()
                .withNumberOfRepayments("3").withRepaymentEveryAfter("1").withRepaymentFrequencyTypeAsMonths().withInterestRatePerPeriod("0")
                .withInterestTypeAsFlatBalance().withAmortizationTypeAsEqualPrincipalPayments()
                .withInterestCalculationPeriodTypeSameAsRepaymentPeriod().withExpectedDisbursementDate(disbursementDate)
                .withSubmittedOnDate(disbursementDate).build(clientId.toString(), productId.toString(), null);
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

    private void workingDays(final String recurrence, final Integer rescheduleType) {
        final Map workingDays = new HashMap<>();
        workingDays.put("recurrence", recurrence);
        workingDays.put("repaymentRescheduleType", rescheduleType);
        workingDays.put("extendTermForDailyRepayments", false);
        workingDays.put("locale", "en");
        Utils.performServerPut(this.requestSpec, this.ok, url("workingdays"), json(workingDays), "");
    }

    private void rescheduleOnHolidays(final Boolean enabled) {
        GlobalConfigurationHelper.updateEnabledFlagForGlobalConfiguration(this.requestSpec, this.ok, this.rescheduleOnHolidaysId.toString(),
                enabled);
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

    private static List<Integer> date(final int year, final int month, final int day) {
        return Arrays.asList(year, month, day);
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
}
