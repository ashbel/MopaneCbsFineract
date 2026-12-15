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
package org.apache.fineract.mopane.whatsapp.service;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

@Component
public class WhatsAppPhoneNumberNormalizer {

    public String normalize(final String rawMobileNo, final String defaultCountryCode) {
        if (StringUtils.isBlank(rawMobileNo)) {
            return null;
        }
        String digits = rawMobileNo.trim().replaceAll("[^0-9+]", "");
        if (digits.startsWith("+")) {
            digits = digits.substring(1);
        }
        digits = digits.replaceAll("[^0-9]", "");
        if (digits.length() == 0) {
            return null;
        }
        final String country = StringUtils.defaultIfEmpty(defaultCountryCode, "263").replaceAll("[^0-9]", "");
        if (digits.startsWith("00") && digits.length() > 4) {
            digits = digits.substring(2);
        }
        if (digits.startsWith(country)) {
            return digits;
        }
        if (digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        return country + digits;
    }
}
