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
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class DatatableBooleanParserTest {

    @Test
    public void acceptsTheWordsCommonsLang2Accepted() {
        for (final String value : new String[] { "true", "TRUE", "True", "tRuE", "on", "ON", "On", "yes", "YES", "Yes" }) {
            assertEquals(value, Boolean.TRUE, DatatableBooleanParser.parse(value));
        }
        for (final String value : new String[] { "false", "FALSE", "False", "fAlSe", "off", "OFF", "Off", "no", "NO", "No" }) {
            assertEquals(value, Boolean.FALSE, DatatableBooleanParser.parse(value));
        }
    }

    @Test
    public void rejectsTheShortFormsCommonsLang3AddedAndOtherValues() {
        for (final String value : new String[] { "y", "Y", "n", "N", "t", "T", "f", "F", "1", "0", "", " ", " true", "true ",
                "yess", "2", "null" }) {
            assertNull("'" + value + "'", DatatableBooleanParser.parse(value));
        }
        assertNull(DatatableBooleanParser.parse(null));
    }
}
