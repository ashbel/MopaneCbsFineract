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

import org.apache.fineract.integrationtests.common.Utils;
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
 * Dates on groups and centers, which moved to java.time: activation, submission and closure dates and the timeline,
 * the date checks on create, activate and close, the center template's date, a center's meeting calendar and the
 * collection sheet's meeting date lookup.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class GroupDatesIntegrationTest {

    private static final String API = "/fineract-provider/api/v1/";
    private static final int GROUP_CLOSURE_REASON_CODE = 15;

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification badRequest;
    private ResponseSpecification forbidden;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
        this.forbidden = new ResponseSpecBuilder().expectStatusCode(403).build();
    }

    @Test
    public void groupDates() {
        final Integer groupId = Utils.performServerPost(this.requestSpec, this.ok, url("groups"),
                json(group("active", true, "submittedOnDate", "28 February 2016", "activationDate", "29 February 2016")), "groupId");
        Map group = get("groups/" + groupId);
        assertEquals(date(2016, 2, 29), group.get("activationDate"));
        Map timeline = (Map) group.get("timeline");
        assertEquals(date(2016, 2, 28), timeline.get("submittedOnDate"));
        assertEquals(date(2016, 2, 29), timeline.get("activatedOnDate"));

        Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("groups"),
                json(group("active", true, "submittedOnDate", "01 March 2016", "activationDate", "29 February 2016")), "errors"));
        assertEquals("error.msg.group.submittedOnDate.after.activation.date", error.get("userMessageGlobalisationCode"));
        assertEquals("2016-03-01", argValue(error, 0));

        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("groups"),
                json(group("active", true, "activationDate", "01 January 2099")), "errors"));
        assertEquals("error.msg.group.activationDate.in.the.future", error.get("userMessageGlobalisationCode"));
        assertEquals(date(2099, 1, 1), argValue(error, 0));

        error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, url("groups"),
                json(group("active", true, "activationDate", "30 February 2016")), "errors"));
        assertEquals("validation.msg.invalid.dateFormat.format", error.get("userMessageGlobalisationCode"));
        assertEquals("activationDate", error.get("parameterName"));

        // closing before the activation date is refused, with both dates in the message
        final Integer reasonId = Utils.performServerPost(this.requestSpec, this.ok, url("codes/" + GROUP_CLOSURE_REASON_CODE + "/codevalues"),
                json(Map.of("name", Utils.randomNameGenerator("Reason_", 6), "isActive", true)), "subResourceId");
        error = firstError(Utils.performServerPost(this.requestSpec, this.forbidden, command("groups/" + groupId, "close"),
                json(withDates(Map.of("closureDate", "28 February 2016", "closureReasonId", reasonId))), "errors"));
        assertEquals("error.msg.Group.close.date.cannot.before.group.actvation.date", error.get("userMessageGlobalisationCode"));
        assertEquals("The Group closure Date 2016-02-28 cannot be before the group Activation Date 2016-02-29.",
                error.get("defaultUserMessage"));
        assertEquals(date(2016, 2, 28), argValue(error, 0));
        assertEquals(date(2016, 2, 29), argValue(error, 1));

        Utils.performServerPost(this.requestSpec, this.ok, command("groups/" + groupId, "close"),
                json(withDates(Map.of("closureDate", "15 March 2016", "closureReasonId", reasonId))), "resourceId");
        timeline = (Map) get("groups/" + groupId).get("timeline");
        assertEquals(date(2016, 3, 15), timeline.get("closedOnDate"));
    }

    @Test
    public void pendingGroupActivation() {
        final Integer groupId = Utils.performServerPost(this.requestSpec, this.ok, url("groups"),
                json(group("active", false, "submittedOnDate", "28 February 2016")), "groupId");
        assertEquals(null, get("groups/" + groupId).get("activationDate"));

        final Map error = firstError(Utils.performServerPost(this.requestSpec, this.badRequest, command("groups/" + groupId, "activate"),
                json(withDates(Map.of("activationDate", "27 February 2016"))), "errors"));
        assertEquals("error.msg.group.submittedOnDate.after.activation.date", error.get("userMessageGlobalisationCode"));

        Utils.performServerPost(this.requestSpec, this.ok, command("groups/" + groupId, "activate"),
                json(withDates(Map.of("activationDate", "29 February 2016"))), "resourceId");
        final Map group = get("groups/" + groupId);
        assertEquals(date(2016, 2, 29), group.get("activationDate"));
        assertEquals(date(2016, 2, 28), ((Map) group.get("timeline")).get("submittedOnDate"));
    }

    @Test
    public void centerDates() {
        // the template proposes the tenant's today
        final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        assertEquals(date(today.getYear(), today.getMonthValue(), today.getDayOfMonth()),
                Utils.performServerGet(this.requestSpec, this.ok, url("centers/template") + "&officeId=1", "activationDate"));

        final Integer staffId = StaffHelper.createStaff(this.requestSpec, this.ok);
        final Map center = withDates(Map.of("officeId", 1, "name", Utils.randomNameGenerator("Center_", 8), "active", true,
                "submittedOnDate", "29 February 2016", "activationDate", "29 February 2016", "staffId", staffId));
        final Integer centerId = Utils.performServerPost(this.requestSpec, this.ok, url("centers"), json(center), "resourceId");
        final Map stored = get("centers/" + centerId);
        assertEquals(date(2016, 2, 29), stored.get("activationDate"));
        assertEquals(date(2016, 2, 29), ((Map) stored.get("timeline")).get("activatedOnDate"));

        // a new loan officer writes a staff assignment history record dated today
        final Integer otherStaffId = StaffHelper.createStaff(this.requestSpec, this.ok);
        Utils.performServerPut(this.requestSpec, this.ok, url("centers/" + centerId),
                json(Map.of("name", stored.get("name"), "staffId", otherStaffId)), "resourceId");

        // weekly meetings on Mondays
        Utils.performServerPost(this.requestSpec, this.ok, url("centers/" + centerId + "/calendars"), json(withDates(Map.of("title",
                "meeting", "typeId", 1, "startDate", "07 March 2016", "frequency", 2, "interval", 1, "repeatsOnDay", 1, "repeating", true))),
                "resourceId");
        final Map calendar = (Map) Utils.performServerGet(this.requestSpec, this.ok,
                url("centers/" + centerId) + "&associations=collectionMeetingCalendar", "collectionMeetingCalendar");
        assertEquals(date(2016, 3, 7), calendar.get("startDate"));
        // holidays other tests create can move meetings off Monday, so only the shape is checked
        assertDates((List<List<Integer>>) calendar.get("recurringDates"));
        final List<List<Integer>> nextTen = (List<List<Integer>>) calendar.get("nextTenRecurringDates");
        assertEquals(10, nextTen.size());
        assertDates(nextTen);
        assertDates(Arrays.asList((List<Integer>) calendar.get("recentEligibleMeetingDate")));

        // the collection sheet's centers for a meeting date (none have loans here)
        final List centers = Utils.performServerGet(this.requestSpec, this.ok, url("centers") + "&officeId=1&staffId=" + otherStaffId
                + "&meetingDate=14 March 2016&dateFormat=dd MMMM yyyy&locale=en", "");
        assertTrue(centers.toString(), centers.isEmpty());
    }

    private static void assertDates(final List<List<Integer>> dates) {
        assertTrue(dates.toString(), !dates.isEmpty());
        for (final List<Integer> value : dates) {
            assertEquals(value.toString(), 3, value.size());
            LocalDate.of(value.get(0), value.get(1), value.get(2));
        }
    }

    private Map get(final String path) {
        return Utils.performServerGet(this.requestSpec, this.ok, url(path), "");
    }

    private static Map group(final Object... keysAndValues) {
        final Map map = withDates(Map.of("officeId", 1, "name", Utils.randomNameGenerator("Group_", 8)));
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    private static Map withDates(final Map values) {
        final Map map = new HashMap(values);
        map.put("dateFormat", "dd MMMM yyyy");
        map.put("locale", "en");
        return map;
    }

    private static String json(final Map map) {
        return new Gson().toJson(map);
    }

    private static List<Integer> date(final int year, final int month, final int day) {
        return Arrays.asList(year, month, day);
    }

    private static String url(final String path) {
        return API + path + "?" + Utils.TENANT_IDENTIFIER;
    }

    private static String command(final String path, final String command) {
        return url(path) + "&command=" + command;
    }

    private static Map firstError(final Object errors) {
        return (Map) ((List) errors).get(0);
    }

    private static Object argValue(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }
}
