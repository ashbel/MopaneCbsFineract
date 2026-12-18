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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.fineract.integrationtests.common.CalendarHelper;
import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.GroupHelper;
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
 * Dates of group meetings, as clients see them: meeting dates come out as {@code [year, month, day]}, only dates the
 * group's calendar recurs on are accepted, a date can hold one meeting only, attendance cannot be taken ahead of time,
 * and a meeting can be moved to another date of its calendar.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class MeetingDatesIntegrationTest {

    private static final ZoneId TENANT_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH);

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;
    private ResponseSpecification forbidden;
    private Integer clientId;
    private Integer groupId;
    private Integer calendarId;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.forbidden = new ResponseSpecBuilder().expectStatusCode(403).build();

        this.clientId = ClientHelper.createClient(this.requestSpec, this.ok, "01 January 2016");
        this.groupId = GroupHelper.createGroup(this.requestSpec, this.ok, "01 January 2016");
        GroupHelper.associateClient(this.requestSpec, this.ok, this.groupId.toString(), this.clientId.toString());
        // weekly on Mondays, from Monday 7 March 2016
        this.calendarId = CalendarHelper.createMeetingCalendarForGroup(this.requestSpec, this.ok, this.groupId, "07 March 2016", "2",
                "1", "1");
    }

    @Test
    public void meetingsKeepToTheirCalendar() {
        // the template relays the calendar's dates
        final Map calendar = Utils.performServerGet(this.requestSpec, this.ok, meetings("/template") + "&calendarId=" + this.calendarId,
                "calendarData");
        assertEquals(Arrays.asList(2016, 3, 7), calendar.get("startDate"));
        assertEquals(10, ((List) calendar.get("nextTenRecurringDates")).size());
        assertTrue(((List) calendar.get("recurringDates")).size() > 0);
        assertNull(calendar.get("recentEligibleMeetingDate"));

        final Integer first = create("14 March 2016", this.ok, "resourceId");
        final Map meeting = Utils.performServerGet(this.requestSpec, this.ok, meetings("/" + first), "");
        assertEquals(Arrays.asList(2016, 3, 14), meeting.get("meetingDate"));
        assertEquals(1, ((List) meeting.get("clientsAttendance")).size());
        create("28 March 2016", this.ok, "resourceId");
        final List<Map> all = Utils.performServerGet(this.requestSpec, this.ok, meetings(""), "");
        assertEquals(2, all.size());
        assertTrue(all.toString(), all.stream().anyMatch(m -> Arrays.asList(2016, 3, 28).equals(m.get("meetingDate"))));

        // a Tuesday is not a meeting date of this calendar
        Map error = firstError(create("15 March 2016", this.forbidden, "errors"));
        assertEquals("error.msg.calendar.meeting.not.valid.recurring.date", error.get("userMessageGlobalisationCode"));
        assertEquals("2016-03-15", arg(error, 0));

        // one meeting per date
        error = firstError(create("14 March 2016", this.forbidden, "errors"));
        assertEquals("error.msg.meeting.duplicate", error.get("userMessageGlobalisationCode"));
        assertEquals("meetingDate", error.get("parameterName"));
        assertEquals("A meeting with date '2016-03-14' already exists", error.get("defaultUserMessage"));
        assertEquals(Arrays.asList(2016, 3, 14), arg(error, 0));

        // no attendance ahead of time
        final LocalDate future = nextMondayMidMonth(LocalDate.now(TENANT_ZONE));
        error = firstError(create(FORMAT.format(future), this.forbidden, "errors"));
        assertEquals("error.msg.meeting.date.cannot.be.a.future.date", error.get("userMessageGlobalisationCode"));
        assertEquals(Arrays.asList(future.getYear(), future.getMonthValue(), future.getDayOfMonth()), arg(error, 0));

        // attendance can be changed afterwards
        final Map changes = Utils.performServerPost(this.requestSpec, this.ok, meetings("/" + first) + "&command=saveOrUpdateAttendance",
                new Gson().toJson(Collections.singletonMap("clientsAttendance", Collections.singletonList(attendance(2)))), "changes");
        assertTrue(changes.toString(), changes.containsKey("clientsAttendance"));
    }

    @Test
    public void meetingsMoveToAnotherDateOfTheirCalendar() {
        final Integer first = create("14 March 2016", this.ok, "resourceId");
        final Integer second = create("28 March 2016", this.ok, "resourceId");

        Map changes = update(first, "21 March 2016", this.ok, "changes");
        assertEquals("21 March 2016", changes.get("meetingDate"));
        assertEquals(Arrays.asList(2016, 3, 21),
                Utils.performServerGet(this.requestSpec, this.ok, meetings("/" + first), "meetingDate"));
        changes = update(first, "21 March 2016", this.ok, "changes");
        assertTrue(changes.toString(), changes == null || changes.isEmpty());

        Map error = firstError(update(first, "22 March 2016", this.forbidden, "errors"));
        assertEquals("error.msg.calendar.meeting.not.valid.recurring.date", error.get("userMessageGlobalisationCode"));
        assertEquals("2016-03-22", arg(error, 0));

        error = firstError(update(second, "21 March 2016", this.forbidden, "errors"));
        assertEquals("error.msg.meeting.duplicate", error.get("userMessageGlobalisationCode"));
        assertEquals(Arrays.asList(2016, 3, 21), arg(error, 0));
        assertEquals(Arrays.asList(2016, 3, 28),
                Utils.performServerGet(this.requestSpec, this.ok, meetings("/" + second), "meetingDate"));
    }

    private <T> T create(final String meetingDate, final ResponseSpecification spec, final String attribute) {
        final Map map = new HashMap();
        map.put("calendarId", this.calendarId);
        map.put("meetingDate", meetingDate);
        map.put("clientsAttendance", Collections.singletonList(attendance(1)));
        map.put("dateFormat", "dd MMMM yyyy");
        map.put("locale", "en");
        return Utils.performServerPost(this.requestSpec, spec, meetings(""), new Gson().toJson(map), attribute);
    }

    private <T> T update(final Integer meetingId, final String meetingDate, final ResponseSpecification spec, final String attribute) {
        final Map map = new HashMap();
        map.put("meetingDate", meetingDate);
        map.put("dateFormat", "dd MMMM yyyy");
        map.put("locale", "en");
        return Utils.performServerPut(this.requestSpec, spec, meetings("/" + meetingId), new Gson().toJson(map), attribute);
    }

    private Map attendance(final int type) {
        final Map map = new HashMap();
        map.put("clientId", this.clientId);
        map.put("attendanceType", type);
        return map;
    }

    private String meetings(final String path) {
        return "/fineract-provider/api/v1/groups/" + this.groupId + "/meetings" + path + "?" + Utils.TENANT_IDENTIFIER;
    }

    /** A Monday after today, away from the start of a month, where calendars may move a meeting. */
    private static LocalDate nextMondayMidMonth(final LocalDate today) {
        LocalDate date = today.plusDays(1);
        while (date.getDayOfWeek() != DayOfWeek.MONDAY || date.getDayOfMonth() < 8 || date.getDayOfMonth() > 28) {
            date = date.plusDays(1);
        }
        return date;
    }

    private static Map firstError(final Object errors) {
        return (Map) ((List) errors).get(0);
    }

    private static Object arg(final Map error, final int index) {
        return ((Map) ((List) error.get("args")).get(index)).get("value");
    }
}
