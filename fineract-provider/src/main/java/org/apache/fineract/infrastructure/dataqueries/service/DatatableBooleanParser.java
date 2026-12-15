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

/**
 * Parses datatable boolean values with the rules commons-lang 2's {@code BooleanUtils.toBooleanObject(String)} used:
 * only true/false, on/off and yes/no, in any letter case. commons-lang3 also accepts y/n, t/f and 1/0; datatables keep
 * rejecting those, as they did before the move to lang3.
 */
final class DatatableBooleanParser {

    private DatatableBooleanParser() {}

    /** @return the parsed value, or {@code null} when the value is null or not one of the accepted words */
    static Boolean parse(final String value) {
        if (value == null) {
            return null;
        }
        if ("true".equalsIgnoreCase(value) || "on".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(value) || "off".equalsIgnoreCase(value) || "no".equalsIgnoreCase(value)) {
            return Boolean.FALSE;
        }
        return null;
    }
}
