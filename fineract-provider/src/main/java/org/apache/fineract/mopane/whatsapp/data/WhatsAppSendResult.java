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
package org.apache.fineract.mopane.whatsapp.data;

public class WhatsAppSendResult {

    private final boolean success;
    private final String wamid;
    private final String errorCode;
    private final String errorMessage;

    public static WhatsAppSendResult success(final String wamid) {
        return new WhatsAppSendResult(true, wamid, null, null);
    }

    public static WhatsAppSendResult failure(final String errorCode, final String errorMessage) {
        return new WhatsAppSendResult(false, null, errorCode, errorMessage);
    }

    private WhatsAppSendResult(final boolean success, final String wamid, final String errorCode, final String errorMessage) {
        this.success = success;
        this.wamid = wamid;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    public boolean isSuccess() {
        return this.success;
    }

    public String getWamid() {
        return this.wamid;
    }

    public String getErrorCode() {
        return this.errorCode;
    }

    public String getErrorMessage() {
        return this.errorMessage;
    }

    public boolean isNotWhatsAppUser() {
        return WhatsAppConstants.META_ERROR_NOT_WHATSAPP_USER.equals(this.errorCode);
    }
}
