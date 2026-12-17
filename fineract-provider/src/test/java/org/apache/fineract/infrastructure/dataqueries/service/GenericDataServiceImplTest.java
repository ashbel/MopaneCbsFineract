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
package org.apache.fineract.infrastructure.dataqueries.service;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.Arrays;

import org.apache.fineract.infrastructure.core.service.RoutingDataSource;
import org.apache.fineract.infrastructure.dataqueries.data.GenericResultsetData;
import org.apache.fineract.infrastructure.dataqueries.data.ResultsetColumnHeaderData;
import org.apache.fineract.infrastructure.dataqueries.data.ResultsetRowData;
import org.junit.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Data table rows as the plain (not generic result set) JSON writes them. Dates are {@code [year, month, day]};
 * date-times are {@code [year, month, day, hour, minute, second, millis]}, which were missing the comma after the day.
 */
public class GenericDataServiceImplTest {

    private final GenericDataServiceImpl service = new GenericDataServiceImpl(mock(RoutingDataSource.class));

    @Test
    public void writesDatesAndDateTimesAsArrays() {
        // MySQL Connector/J 8 gives "2026-12-17T10:15"; older drivers gave "2026-12-17 10:15:00.0"
        for (final String dateTime : new String[] { "2026-12-17T10:15", "2026-12-17 10:15:00.0", "2026-12-17T10:15:30.250" }) {
            final GenericResultsetData data = new GenericResultsetData(
                    Arrays.asList(ResultsetColumnHeaderData.basic("dday", "date"), ResultsetColumnHeaderData.basic("dtime", "datetime")),
                    Arrays.asList(ResultsetRowData.create(Arrays.asList("2016-02-29", dateTime))));

            final JsonArray rows = JsonParser.parseString(this.service.generateJsonFromGenericResultsetData(data)).getAsJsonArray();
            final JsonObject row = rows.get(0).getAsJsonObject();
            assertEquals("[2016,2,29]", row.get("dday").toString());
            assertEquals(dateTime, dateTime.endsWith("30.250") ? "[2026,12,17,10,15,30,250]" : "[2026,12,17,10,15,0,0]",
                    row.get("dtime").toString());
        }
    }
}
