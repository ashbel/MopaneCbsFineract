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
package org.apache.fineract.mopane.whatsapp.domain;

public enum WhatsAppMessageStatusType {

    INVALID(0, "whatsappMessageStatusType.invalid"),
    PENDING(100, "whatsappMessageStatusType.pending"),
    SENT(200, "whatsappMessageStatusType.sent"),
    DELIVERED(300, "whatsappMessageStatusType.delivered"),
    FAILED(400, "whatsappMessageStatusType.failed"),
    READ(500, "whatsappMessageStatusType.read");

    private final Integer value;
    private final String code;

    public static WhatsAppMessageStatusType fromInt(final Integer statusValue) {
        WhatsAppMessageStatusType enumeration = WhatsAppMessageStatusType.INVALID;
        if (statusValue == null) {
            return enumeration;
        }
        switch (statusValue) {
            case 100:
                enumeration = WhatsAppMessageStatusType.PENDING;
            break;
            case 200:
                enumeration = WhatsAppMessageStatusType.SENT;
            break;
            case 300:
                enumeration = WhatsAppMessageStatusType.DELIVERED;
            break;
            case 400:
                enumeration = WhatsAppMessageStatusType.FAILED;
            break;
            case 500:
                enumeration = WhatsAppMessageStatusType.READ;
            break;
            default:
            break;
        }
        return enumeration;
    }

    public static WhatsAppMessageStatusType fromWebhookStatus(final String status) {
        if (status == null) {
            return INVALID;
        }
        if ("sent".equalsIgnoreCase(status)) {
            return SENT;
        }
        if ("delivered".equalsIgnoreCase(status)) {
            return DELIVERED;
        }
        if ("read".equalsIgnoreCase(status)) {
            return READ;
        }
        if ("failed".equalsIgnoreCase(status)) {
            return FAILED;
        }
        return INVALID;
    }

    private WhatsAppMessageStatusType(final Integer value, final String code) {
        this.value = value;
        this.code = code;
    }

    public Integer getValue() {
        return this.value;
    }

    public String getCode() {
        return this.code;
    }
}
