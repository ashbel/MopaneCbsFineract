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
package org.apache.fineract.infrastructure.core.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;


public class ApiErrorMessageArg {

    /**
     * The actual value of the parameter (if any) as passed to API.
     */
    private Object value;

    public static ApiErrorMessageArg from(final Object object) {
        return new ApiErrorMessageArg(object);
    }

    protected ApiErrorMessageArg() {
        //
    }

    public ApiErrorMessageArg(final Object object) {
        this.value = jsonSafe(object);
    }

    public Object getValue() {
        return this.value;
    }

    public void setValue(final Object value) {
        this.value = jsonSafe(value);
    }

    /**
     * Error bodies are written by Jersey's Jackson, which has no java.time support: a date here turned a 400/403 into a
     * 500. Write dates the way Jackson 1 wrote Joda's under Jersey 1, which is also how the API's Gson adapters write
     * them: {@code [year, month, day]} for a {@link java.time.LocalDate}. Arrays and collections are converted element by
     * element: a validator that passes its varargs on as one argument hands over an {@code Object[]} of dates.
     */
    static Object jsonSafe(final Object value) {
        if (value instanceof Object[]) {
            final List<Object> safe = new ArrayList<>();
            for (final Object element : (Object[]) value) {
                safe.add(jsonSafe(element));
            }
            return safe;
        }
        if (value instanceof Collection) {
            final List<Object> safe = new ArrayList<>();
            for (final Object element : (Collection<?>) value) {
                safe.add(jsonSafe(element));
            }
            return safe;
        }
        if (value instanceof java.time.LocalDateTime) {
            final java.time.LocalDateTime dateTime = (java.time.LocalDateTime) value;
            return Arrays.asList(dateTime.getYear(), dateTime.getMonthValue(), dateTime.getDayOfMonth(), dateTime.getHour(),
                    dateTime.getMinute(), dateTime.getSecond(), dateTime.getNano() / 1_000_000);
        }
        if (value instanceof java.time.Instant) { return ((java.time.Instant) value).toEpochMilli(); }
        if (value instanceof java.time.LocalDate) {
            final java.time.LocalDate date = (java.time.LocalDate) value;
            return Arrays.asList(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
        }
        return value;
    }
}