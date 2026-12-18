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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.organisation.StaffHelper;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Staff changes on an active center through {@code PUT /centers/{id}}: reassigning closes the previous staff member's
 * assignment record, and {@code "staffId": null} unassigns (it used to fail with 403 "Unknown data integrity issue",
 * because it wrote a history row without a staff member). The history rows are read back through a temporary Table
 * report, as the test JVM cannot reach the database.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class CenterStaffAssignmentIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
    }

    @Test
    public void reassignAndUnassignStaffOnActiveCenter() {
        final Integer firstStaff = StaffHelper.createStaff(this.requestSpec, this.ok);
        final Integer secondStaff = StaffHelper.createStaff(this.requestSpec, this.ok);
        final String name = Utils.randomNameGenerator("Center_", 6);

        final Map<String, Object> center = new HashMap<>();
        center.put("officeId", 1);
        center.put("name", name);
        center.put("active", true);
        center.put("activationDate", "01 January 2016");
        center.put("staffId", firstStaff);
        center.put("locale", "en");
        center.put("dateFormat", "dd MMMM yyyy");
        final Integer centerId = Utils.performServerPost(this.requestSpec, this.ok, url("centers"), new Gson().toJson(center),
                "resourceId");

        final Integer reportId = Utils.performServerPost(this.requestSpec, this.ok, url("reports"),
                new Gson().toJson(historyReport(centerId)), "resourceId");
        try {
            final String today = Utils.getLocalDateOfTenant().toString();
            assertEquals(List.of(List.of(firstStaff.toString(), "2016-01-01", "")), history(centerId));

            // reassign: the first assignment ends today, the second starts today
            Utils.performServerPut(this.requestSpec, this.ok, url("centers/" + centerId),
                    "{\"name\": \"" + name + "\", \"staffId\": " + secondStaff + "}", "changes");
            assertEquals(secondStaff, Utils.performServerGet(this.requestSpec, this.ok, url("centers/" + centerId), "staffId"));
            assertEquals(List.of(List.of(firstStaff.toString(), "2016-01-01", today), List.of(secondStaff.toString(), today, "")),
                    history(centerId));

            // unassign with staffId null (Gson would drop the null, so the body is written by hand)
            Utils.performServerPut(this.requestSpec, this.ok, url("centers/" + centerId),
                    "{\"name\": \"" + name + "\", \"staffId\": null}", "changes");
            assertNull(Utils.performServerGet(this.requestSpec, this.ok, url("centers/" + centerId), "staffId"));
            assertEquals(List.of(List.of(firstStaff.toString(), "2016-01-01", today), List.of(secondStaff.toString(), today, today)),
                    history(centerId));
        } finally {
            Utils.performServerDelete(this.requestSpec, this.ok, url("reports/" + reportId), "resourceId");
        }
    }

    private static Map<String, Object> historyReport(final Integer centerId) {
        final Map<String, Object> report = new HashMap<>();
        report.put("reportName", reportName(centerId));
        report.put("reportType", "Table");
        report.put("reportSql", "select cast(staff_id as char) staff, date_format(start_date, '%Y-%m-%d') start_date,"
                + " ifnull(date_format(end_date, '%Y-%m-%d'), '') end_date from m_staff_assignment_history"
                + " where centre_id = " + centerId + " order by id");
        return report;
    }

    private static String reportName(final Integer centerId) {
        return "CenterStaffHistoryIT" + centerId;
    }

    /** Each history row of the center as [staff id, start date, end date or ""], oldest first. */
    private List<List<String>> history(final Integer centerId) {
        final String json = Utils.performServerGet(this.requestSpec, this.ok, url("runreports/" + reportName(centerId)), null);
        final List<Map> rows = JsonPath.from(json).getList("data");
        final List<List<String>> history = new ArrayList<>();
        for (final Map row : rows) {
            history.add((List<String>) row.get("row"));
        }
        return history;
    }

    private static String url(final String path) {
        return API + path + (path.contains("?") ? "&" : "?") + Utils.TENANT_IDENTIFIER;
    }
}
