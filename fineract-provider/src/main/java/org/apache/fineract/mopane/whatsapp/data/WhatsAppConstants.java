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

public final class WhatsAppConstants {

    public static final String RESOURCE_NAME = "WHATSAPP";
    public static final String PERMISSION_READ = "READ_WHATSAPP";
    public static final String PERMISSION_UPDATE = "UPDATE_WHATSAPP";

    public static final String AUDIENCE_CLIENT = "CLIENT";
    public static final String AUDIENCE_STAFF = "STAFF";

    public static final String PARAM_ENABLED = "enabled";
    public static final String PARAM_TEMPLATE_NAME = "templateName";
    public static final String PARAM_TEMPLATE_LANGUAGE = "templateLanguage";
    public static final String PARAM_TEMPLATE_PARAM_KEYS = "templateParamKeys";

    public static final String META_ERROR_NOT_WHATSAPP_USER = "131026";

    public static final String TYPE_LOAN_APPROVED = "LOAN_APPROVED";
    public static final String TYPE_LOAN_REJECTED = "LOAN_REJECTED";
    public static final String TYPE_LOAN_REPAYMENT = "LOAN_REPAYMENT";
    public static final String TYPE_CLIENT_ACTIVATED = "CLIENT_ACTIVATED";
    public static final String TYPE_CLIENT_REJECTED = "CLIENT_REJECTED";
    public static final String TYPE_SAVINGS_ACTIVATED = "SAVINGS_ACTIVATED";
    public static final String TYPE_SAVINGS_REJECTED = "SAVINGS_REJECTED";
    public static final String TYPE_SAVINGS_DEPOSIT = "SAVINGS_DEPOSIT";
    public static final String TYPE_SAVINGS_WITHDRAWAL = "SAVINGS_WITHDRAWAL";

    private WhatsAppConstants() {}
}
