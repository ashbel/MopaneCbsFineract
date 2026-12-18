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

import org.apache.fineract.integrationtests.common.Utils;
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
 * The interest rate chart endpoint, {@code /interestratecharts}: a chart created there belongs to the deposit product
 * it names, its slabs take that product's currency, and creating or updating a chart checks it against the product's
 * other charts, and deleting a chart takes it off its product. Creating a chart with slabs, and updating or deleting any
 * chart, used to fail with a server error.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class InterestRateChartApiIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final String OVERLAPPING = "validation.msg.interestchart.chart.overlapping.from.and.end.dates";

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification badRequest;
    private Integer productId;
    private Integer chart2020Id;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();

        // a product (in US dollars) whose chart runs through 2020
        this.productId = FixedDepositProductHelper.createFixedDepositProduct(
                new FixedDepositProductHelper(this.requestSpec, this.ok).withAccountingRuleAsNone().withPeriodRangeChart()
                        .build("01 January 2020", "31 December 2020"), this.requestSpec, this.ok);
        this.chart2020Id = (Integer) productCharts().get(0).get("id");
    }

    @Test
    public void createsAChartForItsProduct() {
        final Integer chartId = Utils.performServerPost(this.requestSpec, this.ok, url("interestratecharts"),
                json(chart("01 January 2021", null)), "resourceId");

        final List<Map> charts = productCharts();
        assertEquals(2, charts.size());
        final Map created = charts.stream().filter(c -> chartId.equals(c.get("id"))).findFirst().get();
        assertEquals(date(2021, 1, 1), created.get("fromDate"));
        final List<Map> slabs = (List) created.get("chartSlabs");
        assertEquals(4, slabs.size());
        for (final Map slab : slabs) {
            assertEquals("USD", ((Map) slab.get("currency")).get("code"));
        }
    }

    @Test
    public void rejectsACreatedChartThatOverlapsAnother() {
        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("interestratecharts"),
                json(chart("01 June 2020", "31 March 2021")), "errors"));
        assertEquals(OVERLAPPING, error.get("userMessageGlobalisationCode"));
        assertEquals(1, productCharts().size());
    }

    @Test
    public void needsAProductToCreateAChart() {
        final Map chart = chart("01 January 2021", null);
        chart.remove("productId");
        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("interestratecharts"), json(chart),
                "errors"));
        assertEquals("validation.msg.interestchart.productId.cannot.be.blank", error.get("userMessageGlobalisationCode"));
    }

    @Test
    public void updatesAChart() {
        final Map changes = Utils.performServerPut(this.requestSpec, this.ok, url("interestratecharts/" + this.chart2020Id),
                json(dates(new HashMap<>(), null, "30 November 2020")), "changes");
        assertEquals("30 November 2020", changes.get("endDate"));
        assertEquals(date(2020, 11, 30), get("interestratecharts/" + this.chart2020Id).get("endDate"));
    }

    @Test
    public void rejectsAnUpdateThatOverlapsAnotherChart() {
        final Integer chart2021Id = Utils.performServerPost(this.requestSpec, this.ok, url("interestratecharts"),
                json(chart("01 January 2021", null)), "resourceId");

        final Map error = firstError(Utils.performServerPut(this.requestSpec, this.badRequest, url("interestratecharts/" + chart2021Id),
                json(dates(new HashMap<>(), "01 December 2020", null)), "errors"));
        assertEquals(OVERLAPPING, error.get("userMessageGlobalisationCode"));
        assertEquals(date(2021, 1, 1), get("interestratecharts/" + chart2021Id).get("fromDate"));
    }

    @Test
    public void deletesAChart() {
        final Integer chart2021Id = Utils.performServerPost(this.requestSpec, this.ok, url("interestratecharts"),
                json(chart("01 January 2021", null)), "resourceId");

        Utils.performServerDelete(this.requestSpec, this.ok, url("interestratecharts/" + chart2021Id), "resourceId");
        final List<Map> charts = productCharts();
        assertEquals(1, charts.size());
        assertEquals(this.chart2020Id, charts.get(0).get("id"));
    }

    private List<Map> productCharts() {
        return Utils.performServerGet(this.requestSpec, this.ok, url("interestratecharts") + "&productId=" + this.productId, "");
    }

    private Map chart(final String fromDate, final String endDate) {
        final Map chart = new HashMap<>();
        chart.put("productId", this.productId);
        chart.put("name", Utils.randomNameGenerator("chart_", 5));
        chart.put("chartSlabs", new FixedDepositProductHelper(this.requestSpec, this.ok).constructChartSlabWithPeriodRange());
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
}
