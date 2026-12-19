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
package org.apache.fineract.infrastructure.bulkimport.importhandler.helper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

import org.apache.fineract.infrastructure.core.api.JavaTimeMonthDayAdapter;
import org.apache.fineract.organisation.staff.data.StaffData;
import org.apache.fineract.portfolio.charge.data.ChargeData;
import org.apache.fineract.portfolio.loanaccount.data.LoanAccountData;
import org.apache.fineract.portfolio.note.data.NoteData;
import org.apache.fineract.useradministration.data.AppUserData;
import org.junit.Test;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonIOException;

/**
 * Import handlers serialise the rows they read with their own Gson. Once a data class reachable from a row holds a
 * java.time date (as {@link StaffData} does), a Gson without a java.time adapter fails on the whole row, even when
 * that field is null: the client, loan and savings imports all broke this way.
 */
public class DateSerializerTest {

    @SuppressWarnings("unused")
    private static final class Row {

        private final org.joda.time.LocalDate submittedOnDate = new org.joda.time.LocalDate(2016, 2, 29);
        private final java.time.LocalDate activationDate = java.time.LocalDate.of(2016, 3, 1);
        private final Collection<StaffData> staffOptions = null;
    }

    @Test
    public void writesJodaAndJavaTimeDatesInTheImportFormat() {
        final String json = DateSerializer.registerOn(new GsonBuilder(), "dd MMMM yyyy").create().toJson(new Row());
        assertEquals("{\"submittedOnDate\":\"29 February 2016\",\"activationDate\":\"01 March 2016\"}", json);
    }

    @Test
    public void aJodaOnlyGsonFailsOnTheSameRow() {
        final GsonBuilder jodaOnly = new GsonBuilder().registerTypeAdapter(org.joda.time.LocalDate.class,
                new DateSerializer("dd MMMM yyyy"));
        try {
            jodaOnly.create().toJson(new Row());
            fail("expected Gson to refuse java.time.LocalDate without an adapter");
        } catch (JsonIOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("java.time.LocalDate"));
        }
    }

    @Test
    public void importHandlersRegisterBothDateTypes() throws IOException {
        final Path root = Paths.get("src/main/java/org/apache/fineract/infrastructure/bulkimport");
        assertTrue("run from the fineract-provider directory", Files.isDirectory(root));
        final List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(p -> p.toString().endsWith(".java") && !p.endsWith("DateSerializer.java")).forEach(p -> {
                try {
                    final String source = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                    // every import Gson must know both date types, including handlers that register no date
                    // adapter at all: what a row's data class can reach decides, not what the handler expects
                    if (source.contains("new DateSerializer(") || source.contains("new JavaTimeDateSerializer(")
                            || count(source, "new GsonBuilder(") != count(source, "DateSerializer.registerOn(")) {
                        offenders.add(root.relativize(p).toString());
                    }
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        assertTrue("Call DateSerializer.registerOn(gsonBuilder, dateFormat) on every GsonBuilder in: " + offenders,
                offenders.isEmpty());
    }

    @Test
    public void userImportGsonHandlesStaffDates() {
        // AppUserData holds a StaffData: a Gson without registerOn cannot even build its serializer
        DateSerializer.registerOn(new GsonBuilder(), "dd MMMM yyyy").create().getAdapter(AppUserData.class);
        try {
            new GsonBuilder().create().getAdapter(AppUserData.class);
            fail("expected a bare Gson to refuse AppUserData");
        } catch (JsonIOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("java.time.LocalDate"));
        }
    }

    @Test
    public void loanImportGsonHandlesNoteTimestamps() {
        // LoanAccountData holds NoteData, whose timestamps are java.time Instants
        DateSerializer.registerOn(new GsonBuilder(), "dd MMMM yyyy").create().getAdapter(LoanAccountData.class);
        final NoteData note = new NoteData(1L, null, null, 2L, null, null, null, null, "n", java.time.Instant.ofEpochMilli(1456704000000L),
                1L, "mifos", null, null, null);
        final String json = DateSerializer.registerOn(new GsonBuilder(), "dd MMMM yyyy").create().toJson(note);
        assertTrue(json, json.contains("\"createdOn\":1456704000000"));
        try {
            new GsonBuilder().registerTypeAdapter(java.time.LocalDate.class, new JavaTimeDateSerializer("dd MMMM yyyy"))
                    .registerTypeAdapter(org.joda.time.LocalDate.class, new DateSerializer("dd MMMM yyyy"))
                    .registerTypeAdapter(java.time.MonthDay.class, new JavaTimeMonthDayAdapter())
                    .registerTypeAdapter(java.time.LocalTime.class, new org.apache.fineract.infrastructure.core.api.JavaTimeLocalTimeAdapter()).create()
                    .getAdapter(LoanAccountData.class);
            fail("expected a Gson without an Instant adapter to refuse LoanAccountData");
        } catch (JsonIOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("java.time.Instant"));
        }
    }

    @Test
    public void importGsonWritesChargeMonthDays() {
        // loan, savings and client rows reach ChargeData, whose fee month and day is a java.time MonthDay
        DateSerializer.registerOn(new GsonBuilder(), "dd MMMM yyyy").create().getAdapter(ChargeData.class);
        final String json = DateSerializer.registerOn(new GsonBuilder(), "dd MMMM yyyy").create()
                .toJson(java.util.Collections.singletonMap("feeOnMonthDay", java.time.MonthDay.of(2, 29)));
        assertEquals("{\"feeOnMonthDay\":[2,29]}", json);
        try {
            new GsonBuilder().registerTypeAdapter(java.time.LocalDate.class, new JavaTimeDateSerializer("dd MMMM yyyy"))
                    .registerTypeAdapter(java.time.Instant.class, new org.apache.fineract.infrastructure.core.api.JavaTimeInstantAdapter())
                    .create().getAdapter(ChargeData.class);
            fail("expected a Gson without a MonthDay adapter to refuse ChargeData");
        } catch (JsonIOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("java.time.MonthDay"));
        }
    }

    @Test
    public void everyGsonThatWritesInstantsAlsoWritesLocalTimes() throws IOException {
        // calendars hold a java.time LocalTime that Gson cannot reach by reflection on Java 17+
        final Path root = Paths.get("src/main/java/org/apache/fineract");
        assertTrue("run from the fineract-provider directory", Files.isDirectory(root));
        final List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(p -> p.toString().endsWith(".java")).forEach(p -> {
                try {
                    final String source = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                    if (count(source, "Instant.class, new JavaTimeInstantAdapter(") != count(source,
                            "LocalTime.class, new JavaTimeLocalTimeAdapter(")) {
                        offenders.add(root.relativize(p).toString());
                    }
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        assertTrue("Register JavaTimeLocalTimeAdapter next to JavaTimeInstantAdapter in: " + offenders, offenders.isEmpty());
    }

    private static int count(final String source, final String needle) {
        int n = 0;
        for (int i = source.indexOf(needle); i >= 0; i = source.indexOf(needle, i + needle.length())) {
            n++;
        }
        return n;
    }
}
