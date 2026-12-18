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

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.OfficeHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.loans.LoanApplicationTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanProductTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanTransactionHelper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Dates of floating rates, of a loan whose interest follows a floating rate, and of the ad hoc loan search, as clients
 * see them: dates come out as {@code [year, month, day]}, the date rules give the same errors with the same arguments,
 * and a floating rate's periods change a loan's interest from the same days as under Joda-Time.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class FloatingRateAndSearchDatesIntegrationTest {

    private static final String FLOATING_RATES = "/fineract-provider/api/v1/floatingrates";
    private static final ZoneId TENANT_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH);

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
    public void floatingRatePeriodsDriveTheLoansInterest() {
        final LocalDate today = LocalDate.now(TENANT_ZONE);
        final LocalDate base = today.withDayOfMonth(1).plusMonths(2);
        final LocalDate baseRise = base.plusMonths(6);
        final LocalDate differential = base.plusMonths(2);
        final LocalDate fixed = base.plusMonths(8);

        // one base lending rate per tenant: reuse it if an earlier test made one; updating it retires its future periods
        final Integer baseRateId = baseLendingRate(Arrays.asList(period(base, "8", false), period(baseRise, "9", false)));
        List<Map> periods = ratePeriods(baseRateId);
        assertEquals(Arrays.asList(ymd(base), ymd(baseRise)), activeFromDates(periods));

        final Integer rateId = Utils.performServerPost(this.requestSpec, this.ok, url(FLOATING_RATES),
                json("name", Utils.randomNameGenerator("FloatingDates_", 6), "isBaseLendingRate", false, "isActive", true, "ratePeriods",
                        Arrays.asList(period(differential, "2", true), period(fixed, "12", false))),
                "resourceId");
        final Map rate = Utils.performServerGet(this.requestSpec, this.ok, FLOATING_RATES + "/" + rateId + "?" + Utils.TENANT_IDENTIFIER, "");
        assertTrue("createdOn " + rate.get("createdOn"), today(rate.get("createdOn")));
        assertTrue("modifiedOn " + rate.get("modifiedOn"), today(rate.get("modifiedOn")));
        periods = (List<Map>) rate.get("ratePeriods");
        assertEquals(Arrays.asList(ymd(differential), ymd(fixed)), activeFromDates(periods));
        for (final Map period : periods) {
            assertTrue("period createdOn " + period.get("createdOn"), today(period.get("createdOn")));
        }

        // a period must start after tomorrow, and no two periods on the same day
        final List<Map> errors = Utils.performServerPost(this.requestSpec, this.badRequest, url(FLOATING_RATES),
                json("name", Utils.randomNameGenerator("FloatingDates_", 6), "ratePeriods",
                        Arrays.asList(period(today, "2", false), period(today, "3", false))),
                "errors");
        assertEquals(3, errors.size());
        assertEquals("validation.msg.floatingrate.fromDate.is.less.than.date", errors.get(0).get("userMessageGlobalisationCode"));
        assertEquals(ymd(today), arg(errors.get(0), 0));
        assertEquals(ymd(today.plusDays(1)), arg(errors.get(0), 1));
        assertEquals("validation.msg.floatingrate.fromDate.multiple.same.date", errors.get(2).get("userMessageGlobalisationCode"));

        // the loan: a floating-rate product and a loan from today, one repayment a month for 24 months
        final LoanTransactionHelper loans = new LoanTransactionHelper(this.requestSpec, this.ok);
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2014");
        final Map<String, Object> product = new Gson().fromJson(new LoanProductTestBuilder().withPrincipal("100000.00")
                .withNumberOfRepayments("24").withRepaymentAfterEvery("1").withRepaymentTypeAsMonth().withinterestRatePerPeriod("1")
                .withInterestRateFrequencyTypeAsMonths().withInterestTypeAsDecliningBalance()
                .withInterestCalculationPeriodTypeAsRepaymentPeriod(true)
                .withInterestRecalculationDetails(LoanProductTestBuilder.RECALCULATION_COMPOUNDING_METHOD_NONE,
                        LoanProductTestBuilder.RECALCULATION_STRATEGY_REDUCE_EMI_AMOUN,
                        LoanProductTestBuilder.INTEREST_APPLICABLE_STRATEGY_ON_PRE_CLOSE_DATE)
                .withInterestRecalculationRestFrequencyDetails(LoanProductTestBuilder.RECALCULATION_FREQUENCY_TYPE_DAILY, "0", null, null)
                .build(null), new TypeToken<Map<String, Object>>() {}.getType());
        product.remove("interestRatePerPeriod");
        product.remove("interestRateFrequencyType");
        product.put("isLinkedToFloatingInterestRates", true);
        product.put("floatingRatesId", rateId);
        product.put("interestRateDifferential", "0.5");
        product.put("isFloatingInterestRateCalculationAllowed", true);
        product.put("minDifferentialLendingRate", "0");
        product.put("defaultDifferentialLendingRate", "1");
        product.put("maxDifferentialLendingRate", "5");
        final Integer productId = loans.getLoanProductId(new Gson().toJson(product));

        // the loan bulk-import template lists every product; one with no interest rate of its own used to fail it
        final RequestSpecification templateSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        templateSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        final Sheet products;
        try {
            products = new LoanTransactionHelper(templateSpec, this.ok).getLoanWorkbook("dd MMMM yyyy").getSheet("Products");
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
        boolean listed = false;
        for (final Row row : products) {
            final Cell name = row.getCell(1);
            listed |= name != null && name.getCellType() == CellType.STRING && product.get("name").equals(name.getStringCellValue());
        }
        assertTrue("floating-rate product missing from the loan template", listed);

        final Map<String, Object> application = new Gson().fromJson(new LoanApplicationTestBuilder().withPrincipal("100000.00")
                .withLoanTermFrequency("24").withLoanTermFrequencyAsMonths().withNumberOfRepayments("24").withRepaymentEveryAfter("1")
                .withRepaymentFrequencyTypeAsMonths().withInterestRatePerPeriod("1").withAmortizationTypeAsEqualInstallments()
                .withInterestTypeAsDecliningBalance().withInterestCalculationPeriodTypeAsDays()
                .withExpectedDisbursementDate(FORMAT.format(today)).withSubmittedOnDate(FORMAT.format(today))
                .build(clientId.toString(), productId.toString(), null), new TypeToken<Map<String, Object>>() {}.getType());
        application.remove("interestRatePerPeriod");
        application.put("isFloatingInterestRate", true);
        application.put("interestRateDifferential", "1");
        final Integer loanId = loans.getLoanId(new Gson().toJson(application));
        assertNotNull(loanId);

        // The rate each period's interest implies, as the Joda code computed it: nothing before the floating rate's first
        // period; then that period's 2% over the base lending rate on the day the period starts (8%), plus the product's
        // and the loan's differentials (0.5% + 1%); the base rate's later rise to 9% is not picked up; and from the 12%
        // period on, 12% plus the differentials. Periods that straddle a change fall in between.
        final List<Map> schedule = (List<Map>) Utils.performServerGet(this.requestSpec, this.ok,
                "/fineract-provider/api/v1/loans/" + loanId + "?associations=repaymentSchedule&" + Utils.TENANT_IDENTIFIER,
                "repaymentSchedule.periods");
        final Map<LocalDate, BigDecimal> rateOnDueDate = new HashMap<>();
        BigDecimal opening = null;
        for (final Map period : schedule) {
            if (period.get("period") == null) {
                opening = new BigDecimal(String.valueOf(period.get("principalLoanBalanceOutstanding")));
                continue;
            }
            final LocalDate from = date(period.get("fromDate"));
            final LocalDate due = date(period.get("dueDate"));
            final BigDecimal interest = new BigDecimal(String.valueOf(period.get("interestOriginalDue")));
            // annual percentage implied by the period's interest on its opening balance over its days
            final BigDecimal days = BigDecimal.valueOf(due.toEpochDay() - from.toEpochDay());
            rateOnDueDate.put(due, interest.multiply(BigDecimal.valueOf(36500)).divide(opening.multiply(days), 1,
                    BigDecimal.ROUND_HALF_UP));
            opening = new BigDecimal(String.valueOf(period.get("principalLoanBalanceOutstanding")));
        }
        assertEquals(24, rateOnDueDate.size());
        for (final Map.Entry<LocalDate, BigDecimal> entry : rateOnDueDate.entrySet()) {
            final LocalDate due = entry.getKey();
            final LocalDate from = due.minusMonths(1);
            final String expected;
            if (!due.isAfter(differential)) {
                expected = "0.0";
            } else if (from.isBefore(differential)) {
                expected = "between 0.0 and 11.5";
            } else if (!due.isAfter(fixed)) {
                expected = "11.5";
            } else if (from.isBefore(fixed)) {
                expected = "between 11.5 and 13.5";
            } else {
                expected = "13.5";
            }
            final BigDecimal actual = entry.getValue();
            if (expected.startsWith("between")) {
                final String[] bounds = expected.substring("between ".length()).split(" and ");
                assertTrue(due + ": " + actual + " not " + expected, actual.compareTo(new BigDecimal(bounds[0])) > 0
                        && actual.compareTo(new BigDecimal(bounds[1])) < 0);
            } else {
                assertEquals(due.toString(), new BigDecimal(expected), actual);
            }
        }
    }

    @Test
    public void adHocLoanSearchFiltersByDate() {
        final LoanTransactionHelper loans = new LoanTransactionHelper(this.requestSpec, this.ok);
        final Integer officeId = new OfficeHelper(this.requestSpec, this.ok).createOffice("01 January 2015");
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2015", officeId.toString());
        final Integer productId = loans.getLoanProductId(new LoanProductTestBuilder().withPrincipal("10000.00").withNumberOfRepayments("4")
                .withRepaymentAfterEvery("1").withRepaymentTypeAsMonth().withinterestRatePerPeriod("1")
                .withInterestRateFrequencyTypeAsMonths().build(null));
        final Integer loanId = loans.getLoanId(new LoanApplicationTestBuilder().withPrincipal("10000.00").withLoanTermFrequency("4")
                .withLoanTermFrequencyAsMonths().withNumberOfRepayments("4").withRepaymentEveryAfter("1")
                .withRepaymentFrequencyTypeAsMonths().withInterestRatePerPeriod("1").withAmortizationTypeAsEqualInstallments()
                .withInterestTypeAsDecliningBalance().withInterestCalculationPeriodTypeAsDays()
                .withExpectedDisbursementDate("10 March 2016").withSubmittedOnDate("01 March 2016")
                .build(clientId.toString(), productId.toString(), null));
        loans.approveLoan("05 March 2016", loanId);
        loans.disburseLoan("10 March 2016", loanId);

        // the window is inclusive at both ends
        assertEquals(1, searchCount(officeId, productId, "createdDate", "01 March 2016", "01 March 2016"));
        assertEquals(0, searchCount(officeId, productId, "createdDate", "02 March 2016", "31 March 2016"));
        assertEquals(1, searchCount(officeId, productId, "approvalDate", "05 March 2016", "05 March 2016"));
        assertEquals(0, searchCount(officeId, productId, "approvalDate", "01 March 2016", "04 March 2016"));
        assertEquals(1, searchCount(officeId, productId, "disbursalDate", "10 March 2016", "10 March 2016"));
        assertEquals(0, searchCount(officeId, productId, "disbursalDate", "11 March 2016", "31 December 2016"));
    }

    private int searchCount(final Integer officeId, final Integer productId, final String dateOption, final String from, final String to) {
        final List<Map> rows = Utils.performServerPost(this.requestSpec, this.ok, url("/fineract-provider/api/v1/search/advance"),
                json("entities", Arrays.asList("loans"), "loanStatus", Arrays.asList("all"), "loanProducts",
                        Arrays.asList(productId.toString()), "offices", Arrays.asList(officeId.toString()), "loanDateOption", dateOption,
                        "loanFromDate", from, "loanToDate", to),
                "");
        int count = 0;
        for (final Map row : rows) {
            count += ((Number) row.get("count")).intValue();
        }
        return count;
    }

    private Integer baseLendingRate(final List<Map> periods) {
        final List<Map> rates = Utils.performServerGet(this.requestSpec, this.ok, url(FLOATING_RATES), "");
        for (final Map rate : rates) {
            if (Boolean.TRUE.equals(rate.get("isBaseLendingRate")) && Boolean.TRUE.equals(rate.get("isActive"))) {
                final Integer id = (Integer) rate.get("id");
                Utils.performServerPut(this.requestSpec, this.ok, FLOATING_RATES + "/" + id + "?" + Utils.TENANT_IDENTIFIER,
                        json("ratePeriods", periods), "changes");
                return id;
            }
        }
        return Utils.performServerPost(this.requestSpec, this.ok, url(FLOATING_RATES), json("name",
                Utils.randomNameGenerator("BaseRate_", 6), "isBaseLendingRate", true, "isActive", true, "ratePeriods", periods),
                "resourceId");
    }

    private List<Map> ratePeriods(final Integer rateId) {
        return Utils.performServerGet(this.requestSpec, this.ok, FLOATING_RATES + "/" + rateId + "?" + Utils.TENANT_IDENTIFIER,
                "ratePeriods");
    }

    private static List<List<Integer>> activeFromDates(final List<Map> periods) {
        final List<List<Integer>> dates = new ArrayList<>();
        for (final Map period : periods) {
            if (Boolean.TRUE.equals(period.get("isActive"))) {
                dates.add((List<Integer>) period.get("fromDate"));
            }
        }
        dates.sort((a, b) -> date(a).compareTo(date(b)));
        return dates;
    }

    private static Map period(final LocalDate fromDate, final String rate, final boolean differential) {
        final Map map = new HashMap();
        map.put("fromDate", FORMAT.format(fromDate));
        map.put("interestRate", rate);
        if (differential) {
            map.put("isDifferentialToBaseLendingRate", true);
        }
        map.put("dateFormat", "dd MMMM yyyy");
        map.put("locale", "en");
        return map;
    }

    private static String url(final String path) {
        return path + "?" + Utils.TENANT_IDENTIFIER;
    }

    private static String json(final Object... namesAndValues) {
        final Map map = new HashMap();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            map.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        if (!map.containsKey("ratePeriods")) {
            map.put("dateFormat", "dd MMMM yyyy");
            map.put("locale", "en");
        }
        return new Gson().toJson(map);
    }

    private static Object arg(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }

    private static boolean today(final Object ymd) {
        // audit columns are timestamps read as a day in the server's zone
        return Arrays.asList(ymd(LocalDate.now(ZoneOffset.UTC)), ymd(LocalDate.now(TENANT_ZONE)), ymd(LocalDate.now())).contains(ymd);
    }

    private static LocalDate date(final Object ymd) {
        final List<Number> parts = (List<Number>) ymd;
        return LocalDate.of(parts.get(0).intValue(), parts.get(1).intValue(), parts.get(2).intValue());
    }

    private static List<Integer> ymd(final LocalDate date) {
        return Arrays.asList(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }
}
