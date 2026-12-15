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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.fineract.mopane.whatsapp.data.WhatsAppNotificationTypeData;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppNotificationType;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppNotificationTypeRepository;
import org.apache.fineract.mopane.whatsapp.exception.WhatsAppNotificationTypeNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class WhatsAppNotificationTypeReadPlatformServiceImpl implements WhatsAppNotificationTypeReadPlatformService {

    private final WhatsAppNotificationTypeRepository repository;

    @Autowired
    public WhatsAppNotificationTypeReadPlatformServiceImpl(final WhatsAppNotificationTypeRepository repository) {
        this.repository = repository;
    }

    @Override
    public Collection<WhatsAppNotificationTypeData> retrieveAll(final String audience) {
        final List<WhatsAppNotificationType> types;
        if (StringUtils.isBlank(audience)) {
            types = this.repository.findAll();
        } else {
            types = this.repository.findByAudienceOrderByCodeAsc(audience);
        }
        final List<WhatsAppNotificationTypeData> data = new ArrayList<>();
        for (final WhatsAppNotificationType type : types) {
            data.add(map(type));
        }
        return data;
    }

    @Override
    public WhatsAppNotificationTypeData retrieveOne(final Long id) {
        final WhatsAppNotificationType type = this.repository.findById(id).orElse(null);
        if (type == null) {
            throw new WhatsAppNotificationTypeNotFoundException(id);
        }
        return map(type);
    }

    private WhatsAppNotificationTypeData map(final WhatsAppNotificationType type) {
        return new WhatsAppNotificationTypeData(type.getId(), type.getCode(), type.getDisplayName(), type.getAudience(), type.isEnabled(),
                type.getTemplateName(), type.getTemplateLanguage(), type.getTemplateParamKeys(), type.getDescription());
    }
}
