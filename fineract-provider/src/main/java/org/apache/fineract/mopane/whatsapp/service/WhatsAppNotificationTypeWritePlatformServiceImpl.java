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

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.apache.fineract.infrastructure.core.data.ApiParameterError;
import org.apache.fineract.infrastructure.core.data.CommandProcessingResult;
import org.apache.fineract.infrastructure.core.data.CommandProcessingResultBuilder;
import org.apache.fineract.infrastructure.core.data.DataValidatorBuilder;
import org.apache.fineract.infrastructure.core.exception.InvalidJsonException;
import org.apache.fineract.infrastructure.core.exception.PlatformApiDataValidationException;
import org.apache.fineract.infrastructure.core.serialization.FromJsonHelper;
import org.apache.fineract.infrastructure.security.service.PlatformSecurityContext;
import org.apache.fineract.mopane.whatsapp.data.WhatsAppConstants;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppNotificationType;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppNotificationTypeRepository;
import org.apache.fineract.mopane.whatsapp.exception.WhatsAppNotificationTypeNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.google.gson.JsonElement;
import com.google.gson.reflect.TypeToken;

@Service
public class WhatsAppNotificationTypeWritePlatformServiceImpl implements WhatsAppNotificationTypeWritePlatformService {

    private static final Set<String> SUPPORTED_PARAMETERS = new HashSet<>(Arrays.asList(WhatsAppConstants.PARAM_ENABLED,
            WhatsAppConstants.PARAM_TEMPLATE_NAME, WhatsAppConstants.PARAM_TEMPLATE_LANGUAGE, WhatsAppConstants.PARAM_TEMPLATE_PARAM_KEYS));

    private final PlatformSecurityContext context;
    private final FromJsonHelper fromApiJsonHelper;
    private final WhatsAppNotificationTypeRepository repository;

    @Autowired
    public WhatsAppNotificationTypeWritePlatformServiceImpl(final PlatformSecurityContext context, final FromJsonHelper fromApiJsonHelper,
            final WhatsAppNotificationTypeRepository repository) {
        this.context = context;
        this.fromApiJsonHelper = fromApiJsonHelper;
        this.repository = repository;
    }

    @Transactional
    @Override
    public CommandProcessingResult update(final Long id, final String apiRequestBodyAsJson) {
        this.context.authenticatedUser().validateHasPermissionTo(WhatsAppConstants.PERMISSION_UPDATE);
        if (StringUtils.isBlank(apiRequestBodyAsJson)) {
            throw new InvalidJsonException();
        }
        final Type typeOfMap = new TypeToken<Map<String, Object>>() {}.getType();
        this.fromApiJsonHelper.checkForUnsupportedParameters(typeOfMap, apiRequestBodyAsJson, SUPPORTED_PARAMETERS);

        final List<ApiParameterError> dataValidationErrors = new ArrayList<>();
        final DataValidatorBuilder baseDataValidator = new DataValidatorBuilder(dataValidationErrors).resource(WhatsAppConstants.RESOURCE_NAME);
        final JsonElement element = this.fromApiJsonHelper.parse(apiRequestBodyAsJson);

        Boolean enabled = null;
        if (this.fromApiJsonHelper.parameterExists(WhatsAppConstants.PARAM_ENABLED, element)) {
            enabled = this.fromApiJsonHelper.extractBooleanNamed(WhatsAppConstants.PARAM_ENABLED, element);
            baseDataValidator.reset().parameter(WhatsAppConstants.PARAM_ENABLED).value(enabled).notNull();
        }
        String templateName = null;
        if (this.fromApiJsonHelper.parameterExists(WhatsAppConstants.PARAM_TEMPLATE_NAME, element)) {
            templateName = this.fromApiJsonHelper.extractStringNamed(WhatsAppConstants.PARAM_TEMPLATE_NAME, element);
            baseDataValidator.reset().parameter(WhatsAppConstants.PARAM_TEMPLATE_NAME).value(templateName).ignoreIfNull()
                    .notExceedingLengthOf(200);
        }
        String templateLanguage = null;
        if (this.fromApiJsonHelper.parameterExists(WhatsAppConstants.PARAM_TEMPLATE_LANGUAGE, element)) {
            templateLanguage = this.fromApiJsonHelper.extractStringNamed(WhatsAppConstants.PARAM_TEMPLATE_LANGUAGE, element);
            baseDataValidator.reset().parameter(WhatsAppConstants.PARAM_TEMPLATE_LANGUAGE).value(templateLanguage).ignoreIfNull()
                    .notExceedingLengthOf(10);
        }
        String templateParamKeys = null;
        if (this.fromApiJsonHelper.parameterExists(WhatsAppConstants.PARAM_TEMPLATE_PARAM_KEYS, element)) {
            templateParamKeys = this.fromApiJsonHelper.extractStringNamed(WhatsAppConstants.PARAM_TEMPLATE_PARAM_KEYS, element);
            baseDataValidator.reset().parameter(WhatsAppConstants.PARAM_TEMPLATE_PARAM_KEYS).value(templateParamKeys).ignoreIfNull()
                    .notExceedingLengthOf(500);
        }
        if (!dataValidationErrors.isEmpty()) {
            throw new PlatformApiDataValidationException(dataValidationErrors);
        }

        final WhatsAppNotificationType type = this.repository.findById(id).orElse(null);
        if (type == null) {
            throw new WhatsAppNotificationTypeNotFoundException(id);
        }
        final Map<String, Object> changes = type.update(enabled, templateName, templateLanguage, templateParamKeys);
        if (!changes.isEmpty()) {
            this.repository.save(type);
        }
        return new CommandProcessingResultBuilder().withEntityId(id).with(changes).build();
    }
}
