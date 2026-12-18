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

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.fixeddeposit.FixedDepositAccountHelper;
import org.apache.fineract.integrationtests.common.fixeddeposit.FixedDepositProductHelper;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Dates on interest rate charts, which moved to java.time: a chart's from and end dates as created, read and updated,
 * the check that the from date is not after the end date, the check that a product's charts do not overlap, and the
 * chart a fixed deposit account takes, which is the one whose dates cover the day the account was submitted.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class InterestRateChartDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";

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
    public void chartDates() {
        // a product whose chart runs through 2020
        final Integer productId = FixedDepositProductHelper.createFixedDepositProduct(
                new FixedDepositProductHelper(this.requestSpec, this.ok).withAccountingRuleAsNone().withPeriodRangeChart()
                        .build("01 January 2020", "31 December 2020"), this.requestSpec, this.ok);
        final List<Map> charts = Utils.performServerGet(this.requestSpec, this.ok, url("interestratecharts") + "&productId=" + productId,
                "");
        assertEquals(1, charts.size());
        final Integer chartId = (Integer) charts.get(0).get("id");
        assertEquals(date(2020, 1, 1), charts.get(0).get("fromDate"));
        assertEquals(date(2020, 12, 31), charts.get(0).get("endDate"));

        // a chart whose from date is after its end date
        Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("interestratecharts"),
                json(chart(productId, "01 March 2021", "01 February 2021")), "errors"));
        assertEquals("validation.msg.interestchart.fromDate.from.date.is.after.to.date", error.get("userMessageGlobalisationCode"));
        assertEquals(Arrays.asList(date(2021, 3, 1), Arrays.asList()), argValues(error));

        // a product whose two charts overlap (the product checks its charts against each other)
        final Map overlapping = new Gson().fromJson(new FixedDepositProductHelper(this.requestSpec, this.ok).withAccountingRuleAsNone()
                .withPeriodRangeChart().build("01 January 2020", "31 December 2020"), Map.class);
        final Map secondChart = new HashMap((Map) ((List) overlapping.get("charts")).get(0));
        dates(secondChart, "01 June 2020", "31 March 2021");
        ((List) overlapping.get("charts")).add(secondChart);
        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("fixeddepositproducts"), json(overlapping),
                "errors"));
        assertEquals("validation.msg.fixeddeposit.chart.overlapping.from.and.end.dates", error.get("userMessageGlobalisationCode"));
        // one chart's from and end dates, then the other's, as the error's second argument (in either order: the product
        // keeps its charts in a set)
        final List<Object> args = argValues(error);
        assertEquals(2, args.size());
        assertEquals(null, args.get(0));
        final List<List<Integer>> chartDates = (List) args.get(1);
        assertEquals(4, chartDates.size());
        assertEquals(new java.util.HashSet<>(Arrays.asList(Arrays.asList(date(2020, 1, 1), date(2020, 12, 31)),
                Arrays.asList(date(2020, 6, 1), date(2021, 3, 31)))), new java.util.HashSet<>(Arrays.asList(chartDates.subList(0, 2),
                        chartDates.subList(2, 4))));

        // through the product (charts are edited there): the first chart now ends in November, and a second runs from 2021
        final Map firstChart = dates(new HashMap<>(), null, "30 November 2020");
        firstChart.put("id", chartId);
        final Map chart2021 = dates(new HashMap<>(), "01 January 2021", null);
        chart2021.put("chartSlabs", new FixedDepositProductHelper(this.requestSpec, this.ok).constructChartSlabWithPeriodRange());
        final Map productUpdate = new HashMap<>();
        productUpdate.put("charts", Arrays.asList(firstChart, chart2021));
        productUpdate.put("locale", "en");
        final Map changes = Utils.performServerPut(this.requestSpec, this.ok, url("fixeddepositproducts/" + productId),
                json(productUpdate), "changes");
        // a chart's changes give a date as it was sent
        assertEquals("30 November 2020", ((Map) changes.get("chartSlabs")).get("endDate"));
        final List<Map> updated = Utils.performServerGet(this.requestSpec, this.ok, url("interestratecharts") + "&productId=" + productId,
                "");
        assertEquals(2, updated.size());
        final Map first = updated.stream().filter(c -> chartId.equals(c.get("id"))).findFirst().get();
        assertEquals(date(2020, 1, 1), first.get("fromDate"));
        assertEquals(date(2020, 11, 30), first.get("endDate"));
        final Map second = updated.stream().filter(c -> !chartId.equals(c.get("id"))).findFirst().get();
        assertEquals(date(2021, 1, 1), second.get("fromDate"));
        assertEquals(null, second.get("endDate"));

        // an account submitted in 2020 takes the first chart, one submitted in 2021 the second
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2019");
        assertEquals(date(2020, 1, 1), accountChart(clientId, productId, "15 March 2020").get("fromDate"));
        final Map accountChart2021 = accountChart(clientId, productId, "15 March 2021");
        assertEquals(date(2021, 1, 1), accountChart2021.get("fromDate"));
        assertEquals(null, accountChart2021.get("endDate"));
    }

    private Map accountChart(final Integer clientId, final Integer productId, final String submittedOn) {
        final Integer accountId = FixedDepositAccountHelper.applyFixedDepositApplication(
                new FixedDepositAccountHelper(this.requestSpec, this.ok).withSubmittedOnDate(submittedOn).build(clientId.toString(),
                        productId.toString(), "1"), this.requestSpec, this.ok);
        return (Map) get("fixeddepositaccounts/" + accountId + "?associations=all").get("accountChart");
    }

    private Map chart(final Integer productId, final String fromDate, final String endDate) {
        final Map chart = new HashMap<>();
        chart.put("productId", productId);
        chart.put("name", Utils.randomNameGenerator("chart_", 5));
        // no slabs: those of a chart created on its own get no currency, and the insert fails
        chart.put("chartSlabs", new java.util.ArrayList<>());
        return dates(chart, fromDate, endDate);
    }

    private static Map dates(final Map values, final String fromDate, final String endDate) {
        if (fromDate != null) {
            values.put("fromDate", fromDate);
        }
        if (endDate != null) {
            values.put("endDate", endDate);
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

    private static List<Object> argValues(final Map error) {
        final List<Object> values = new java.util.ArrayList<>();
        for (final Object arg : (List) error.get("args")) {
            values.add(((Map) arg).get("value"));
        }
        return values;
    }
}
