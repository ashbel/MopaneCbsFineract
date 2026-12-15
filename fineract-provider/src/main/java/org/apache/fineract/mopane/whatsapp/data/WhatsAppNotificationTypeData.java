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

public class WhatsAppNotificationTypeData {

    private final Long id;
    private final String code;
    private final String displayName;
    private final String audience;
    private final Boolean enabled;
    private final String templateName;
    private final String templateLanguage;
    private final String templateParamKeys;
    private final String description;

    public WhatsAppNotificationTypeData(final Long id, final String code, final String displayName, final String audience,
            final Boolean enabled, final String templateName, final String templateLanguage, final String templateParamKeys,
            final String description) {
        this.id = id;
        this.code = code;
        this.displayName = displayName;
        this.audience = audience;
        this.enabled = enabled;
        this.templateName = templateName;
        this.templateLanguage = templateLanguage;
        this.templateParamKeys = templateParamKeys;
        this.description = description;
    }

    public Long getId() {
        return this.id;
    }

    public String getCode() {
        return this.code;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    public String getAudience() {
        return this.audience;
    }

    public Boolean getEnabled() {
        return this.enabled;
    }

    public String getTemplateName() {
        return this.templateName;
    }

    public String getTemplateLanguage() {
        return this.templateLanguage;
    }

    public String getTemplateParamKeys() {
        return this.templateParamKeys;
    }

    public String getDescription() {
        return this.description;
    }
}
