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

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.apache.commons.lang3.StringUtils;
import org.apache.fineract.infrastructure.core.domain.AbstractPersistableCustom;
import org.apache.fineract.mopane.whatsapp.data.WhatsAppConstants;

@Entity
@Table(name = "m_whatsapp_notification_type", uniqueConstraints = {
        @UniqueConstraint(columnNames = { "code" }, name = "uk_whatsapp_notification_type_code") })
public class WhatsAppNotificationType extends AbstractPersistableCustom<Long> {

    @Column(name = "code", nullable = false, length = 100)
    private String code;

    @Column(name = "display_name", nullable = false, length = 200)
    private String displayName;

    @Column(name = "audience", nullable = false, length = 20)
    private String audience;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "template_name", length = 200)
    private String templateName;

    @Column(name = "template_language", nullable = false, length = 10)
    private String templateLanguage;

    @Column(name = "template_param_keys", length = 500)
    private String templateParamKeys;

    @Column(name = "description", length = 255)
    private String description;

    protected WhatsAppNotificationType() {}

    public Map<String, Object> update(final Boolean enabled, final String templateName, final String templateLanguage,
            final String templateParamKeys) {
        final Map<String, Object> changes = new LinkedHashMap<>();
        if (enabled != null && this.enabled != enabled.booleanValue()) {
            this.enabled = enabled.booleanValue();
            changes.put(WhatsAppConstants.PARAM_ENABLED, this.enabled);
        }
        if (templateName != null && !StringUtils.equals(this.templateName, templateName)) {
            this.templateName = StringUtils.defaultIfEmpty(templateName, null);
            changes.put(WhatsAppConstants.PARAM_TEMPLATE_NAME, this.templateName);
        }
        if (templateLanguage != null && !StringUtils.equals(this.templateLanguage, templateLanguage)) {
            this.templateLanguage = templateLanguage;
            changes.put(WhatsAppConstants.PARAM_TEMPLATE_LANGUAGE, this.templateLanguage);
        }
        if (templateParamKeys != null && !StringUtils.equals(this.templateParamKeys, templateParamKeys)) {
            this.templateParamKeys = StringUtils.defaultIfEmpty(templateParamKeys, null);
            changes.put(WhatsAppConstants.PARAM_TEMPLATE_PARAM_KEYS, this.templateParamKeys);
        }
        return changes;
    }

    public boolean isReadyToSend() {
        return this.enabled && StringUtils.isNotBlank(this.templateName);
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

    public boolean isEnabled() {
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
