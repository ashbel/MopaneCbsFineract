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
package org.apache.fineract.infrastructure.core.api;

import java.lang.reflect.Type;
import java.time.LocalTime;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;

/**
 * Writes a {@link LocalTime} in the shape the API gave a Joda {@code LocalTime}, for which no adapter was registered:
 * Gson wrote the object's own fields, {@code {"iLocalMillis": <milliseconds of the day>, "iChronology": {...}}}. A
 * calendar's {@code meetingTime} is read by clients in that shape, so it is kept.
 */
public class JavaTimeLocalTimeAdapter implements JsonSerializer<LocalTime> {

    @Override
    public JsonElement serialize(final LocalTime src, final Type typeOfSrc, final JsonSerializationContext context) {
        if (src == null) { return null; }
        final JsonObject base = new JsonObject();
        base.add("iMinDaysInFirstWeek", new JsonPrimitive(4));
        final JsonObject chronology = new JsonObject();
        chronology.add("iBase", base);
        final JsonObject time = new JsonObject();
        time.add("iLocalMillis", new JsonPrimitive(src.toNanoOfDay() / 1_000_000));
        time.add("iChronology", chronology);
        return time;
    }
}
