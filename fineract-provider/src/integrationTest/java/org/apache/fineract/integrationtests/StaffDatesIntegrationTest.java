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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.organisation.StaffHelper;
import org.junit.Before;
import org.junit.Test;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Staff dates as clients see them. The staff package uses java.time rather than Joda-Time; dates must still be read,
 * stored and written as {@code [year, month, day]} exactly as before.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class StaffDatesIntegrationTest {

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
    public void joiningDateRoundTrips() {
        final Integer staffId = (Integer) StaffHelper.createStaffMap(this.requestSpec, this.responseSpec).get("resourceId");

        HashMap staff = StaffHelper.getStaff(this.requestSpec, this.responseSpec, staffId);
        assertEquals(Arrays.asList(2011, 9, 20), staff.get("joiningDate"));

        final HashMap<String, Object> changes = new HashMap<>();
        changes.put("joiningDate", "29 February 2016");
        changes.put("dateFormat", "dd MMMM yyyy");
        changes.put("locale", "en");
        StaffHelper.updateStaff(this.requestSpec, this.responseSpec, staffId, changes);

        staff = StaffHelper.getStaff(this.requestSpec, this.responseSpec, staffId);
        assertEquals(Arrays.asList(2016, 2, 29), staff.get("joiningDate"));

        final List<HashMap> all = StaffHelper.getStaffList(this.requestSpec, this.responseSpec);
        for (final HashMap s : all) {
            if (staffId.equals(s.get("id"))) {
                assertEquals(Arrays.asList(2016, 2, 29), s.get("joiningDate"));
            }
        }
    }

    @Test
    public void loanReassignmentTemplateDefaultsToTheTenantsToday() {
        final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        final List<Integer> assignmentDate = Utils.performServerGet(this.requestSpec, this.responseSpec,
                "/fineract-provider/api/v1/loans/loanreassignment/template?officeId=1&" + Utils.TENANT_IDENTIFIER, "assignmentDate");
        assertEquals(Arrays.asList(today.getYear(), today.getMonthValue(), today.getDayOfMonth()), assignmentDate);
    }
}
