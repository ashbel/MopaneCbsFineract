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

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import org.apache.fineract.infrastructure.core.api.JavaTimeInstantAdapter;
import org.apache.fineract.infrastructure.core.api.JavaTimeLocalTimeAdapter;
import org.apache.fineract.infrastructure.core.api.JavaTimeMonthDayAdapter;
import org.joda.time.LocalDate;

import java.lang.reflect.Type;

public class DateSerializer implements JsonSerializer<LocalDate> {

    /**
     * Registers the import's date format for both Joda-Time and java.time dates, and the epoch-millisecond
     * {@link java.time.Instant} and {@link java.time.MonthDay} adapters the API serializer uses. Every import
     * handler's Gson needs all of them while modules move to java.time: Gson builds a serializer for every field type it can reach, null or not,
     * and fails on a java.time type it has no adapter for.
     */
    public static GsonBuilder registerOn(final GsonBuilder gsonBuilder, final String dateFormat) {
        gsonBuilder.registerTypeAdapter(LocalDate.class, new DateSerializer(dateFormat));
        gsonBuilder.registerTypeAdapter(java.time.LocalDate.class, new JavaTimeDateSerializer(dateFormat));
        gsonBuilder.registerTypeAdapter(java.time.Instant.class, new JavaTimeInstantAdapter());
        gsonBuilder.registerTypeAdapter(java.time.LocalTime.class, new JavaTimeLocalTimeAdapter());
        gsonBuilder.registerTypeAdapter(java.time.MonthDay.class, new JavaTimeMonthDayAdapter());
        return gsonBuilder;
    }

    private final String dateFormat;

    public DateSerializer(String dateFormat) {
        this.dateFormat = dateFormat;
    }

    @Override
    public JsonElement serialize(LocalDate src, Type typeOfSrc, JsonSerializationContext context) {
        return new JsonPrimitive(src.toString(dateFormat));
    }
}