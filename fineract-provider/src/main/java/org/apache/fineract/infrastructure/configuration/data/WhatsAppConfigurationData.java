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
package org.apache.fineract.infrastructure.configuration.data;

public class WhatsAppConfigurationData {

    private final String phoneNumberId;
    private final String accessToken;
    private final String graphApiBaseUrl;
    private final String graphApiVersion;
    private final String webhookVerifyToken;
    private final String appSecret;
    private final String defaultCountryCode;

    public WhatsAppConfigurationData(final String phoneNumberId, final String accessToken, final String graphApiBaseUrl,
            final String graphApiVersion, final String webhookVerifyToken, final String appSecret, final String defaultCountryCode) {
        this.phoneNumberId = phoneNumberId;
        this.accessToken = accessToken;
        this.graphApiBaseUrl = graphApiBaseUrl;
        this.graphApiVersion = graphApiVersion;
        this.webhookVerifyToken = webhookVerifyToken;
        this.appSecret = appSecret;
        this.defaultCountryCode = defaultCountryCode;
    }

    public String getPhoneNumberId() {
        return this.phoneNumberId;
    }

    public String getAccessToken() {
        return this.accessToken;
    }

    public String getGraphApiBaseUrl() {
        return this.graphApiBaseUrl;
    }

    public String getGraphApiVersion() {
        return this.graphApiVersion;
    }

    public String getWebhookVerifyToken() {
        return this.webhookVerifyToken;
    }

    public String getAppSecret() {
        return this.appSecret;
    }

    public String getDefaultCountryCode() {
        return this.defaultCountryCode;
    }

    public boolean isConfigured() {
        return this.phoneNumberId != null && this.phoneNumberId.trim().length() > 0 && this.accessToken != null
                && this.accessToken.trim().length() > 0;
    }
}
