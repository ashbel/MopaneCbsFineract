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

import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.fineract.infrastructure.configuration.service.ExternalServicesPropertiesReadPlatformService;
import org.apache.fineract.infrastructure.configuration.data.WhatsAppConfigurationData;
import org.apache.fineract.mopane.whatsapp.data.WhatsAppConstants;
import org.apache.fineract.mopane.whatsapp.data.WhatsAppSendResult;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppMessageStatusType;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppNotificationType;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppNotificationTypeRepository;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppOutboundMessage;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppOutboundMessageRepository;
import org.apache.fineract.organisation.staff.domain.Staff;
import org.apache.fineract.organisation.staff.domain.StaffRepositoryWrapper;
import org.apache.fineract.portfolio.client.domain.Client;
import org.apache.fineract.portfolio.client.domain.ClientRepositoryWrapper;
import org.apache.fineract.useradministration.domain.AppUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.google.gson.Gson;

@Service
public class WhatsAppMessageService {

    private static final Logger logger = LoggerFactory.getLogger(WhatsAppMessageService.class);
    private static final int PAGE_SIZE = 100;

    private final ExternalServicesPropertiesReadPlatformService externalServicesPropertiesReadPlatformService;
    private final WhatsAppNotificationTypeRepository notificationTypeRepository;
    private final WhatsAppOutboundMessageRepository outboundMessageRepository;
    private final WhatsAppApiClient apiClient;
    private final WhatsAppPhoneNumberNormalizer phoneNumberNormalizer;
    private final ClientRepositoryWrapper clientRepository;
    private final StaffRepositoryWrapper staffRepository;
    private final Gson gson = new Gson();

    @Autowired
    public WhatsAppMessageService(final ExternalServicesPropertiesReadPlatformService externalServicesPropertiesReadPlatformService,
            final WhatsAppNotificationTypeRepository notificationTypeRepository,
            final WhatsAppOutboundMessageRepository outboundMessageRepository, final WhatsAppApiClient apiClient,
            final WhatsAppPhoneNumberNormalizer phoneNumberNormalizer, final ClientRepositoryWrapper clientRepository,
            final StaffRepositoryWrapper staffRepository) {
        this.externalServicesPropertiesReadPlatformService = externalServicesPropertiesReadPlatformService;
        this.notificationTypeRepository = notificationTypeRepository;
        this.outboundMessageRepository = outboundMessageRepository;
        this.apiClient = apiClient;
        this.phoneNumberNormalizer = phoneNumberNormalizer;
        this.clientRepository = clientRepository;
        this.staffRepository = staffRepository;
    }

    public void enqueueClientMessage(final String typeCode, final Client client, final Map<String, Object> params) {
        try {
            if (client == null || !client.isNotifyViaWhatsApp()) {
                return;
            }
            final WhatsAppConfigurationData config = loadConfig();
            if (config == null || !config.isConfigured()) {
                return;
            }
            final WhatsAppNotificationType type = this.notificationTypeRepository.findByCode(typeCode);
            if (type == null || !type.isReadyToSend() || !WhatsAppConstants.AUDIENCE_CLIENT.equals(type.getAudience())) {
                return;
            }
            final String mobileNo = this.phoneNumberNormalizer.normalize(client.mobileNo(), config.getDefaultCountryCode());
            if (StringUtils.isBlank(mobileNo)) {
                return;
            }
            final WhatsAppOutboundMessage message = WhatsAppOutboundMessage.pendingClient(type, client, mobileNo, this.gson.toJson(params));
            this.outboundMessageRepository.save(message);
            sendOne(config, message, params);
        } catch (final Exception e) {
            logger.warn("Failed to enqueue client WhatsApp message {}: {}", typeCode, e.getMessage());
        }
    }

    public void enqueueStaffMessage(final String typeCode, final Staff staff, final AppUser appUser, final Map<String, Object> params) {
        try {
            if (staff == null || !staff.isNotifyViaWhatsApp()) {
                return;
            }
            final WhatsAppConfigurationData config = loadConfig();
            if (config == null || !config.isConfigured()) {
                return;
            }
            final WhatsAppNotificationType type = this.notificationTypeRepository.findByCode(typeCode);
            if (type == null || !type.isReadyToSend() || !WhatsAppConstants.AUDIENCE_STAFF.equals(type.getAudience())) {
                return;
            }
            final String mobileNo = this.phoneNumberNormalizer.normalize(staff.mobileNo(), config.getDefaultCountryCode());
            if (StringUtils.isBlank(mobileNo)) {
                return;
            }
            final WhatsAppOutboundMessage message = WhatsAppOutboundMessage.pendingStaff(type, staff, appUser, mobileNo,
                    this.gson.toJson(params));
            this.outboundMessageRepository.save(message);
            sendOne(config, message, params);
        } catch (final Exception e) {
            logger.warn("Failed to enqueue staff WhatsApp message {}: {}", typeCode, e.getMessage());
        }
    }

    @Transactional
    public void sendPendingMessages() {
        final WhatsAppConfigurationData config = loadConfig();
        if (config == null || !config.isConfigured()) {
            return;
        }
        Page<WhatsAppOutboundMessage> page;
        do {
            page = this.outboundMessageRepository.findByStatusEnum(WhatsAppMessageStatusType.PENDING.getValue(),
                    new PageRequest(0, PAGE_SIZE));
            for (final WhatsAppOutboundMessage message : page.getContent()) {
                sendOne(config, message, null);
            }
        } while (page.hasNext() && page.getContent().size() > 0);
    }

    public WhatsAppConfigurationData loadConfig() {
        try {
            return this.externalServicesPropertiesReadPlatformService.getWhatsAppConfiguration();
        } catch (final Exception e) {
            logger.debug("WhatsApp configuration not available: {}", e.getMessage());
            return null;
        }
    }

    private void sendOne(final WhatsAppConfigurationData config, final WhatsAppOutboundMessage message, final Map<String, Object> params) {
        try {
            @SuppressWarnings("unchecked")
            final Map<String, Object> payloadParams = params != null ? params
                    : this.gson.fromJson(message.getPayloadJson(), Map.class);
            final List<String> bodyParameters = this.apiClient.bodyParametersFromPayload(message.getPayloadJson(),
                    message.getNotificationType().getTemplateParamKeys(), payloadParams);
            final WhatsAppSendResult result = this.apiClient.sendTemplate(config, message, bodyParameters);
            if (result.isSuccess()) {
                message.markSent(result.getWamid());
            } else if ("TRANSPORT".equals(result.getErrorCode())) {
                logger.warn("WhatsApp send deferred for message {}: {}", message.getId(), result.getErrorMessage());
            } else {
                message.markFailed(result.getErrorCode(), result.getErrorMessage());
                if (result.isNotWhatsAppUser()) {
                    optOutRecipient(message);
                }
            }
            this.outboundMessageRepository.save(message);
        } catch (final Exception e) {
            logger.warn("WhatsApp send failed for message {}: {}", message.getId(), e.getMessage());
        }
    }

    private void optOutRecipient(final WhatsAppOutboundMessage message) {
        if (message.getClient() != null) {
            final Client client = message.getClient();
            client.disableWhatsAppNotifications();
            this.clientRepository.save(client);
            logger.info("Disabled WhatsApp for client {} because number is not on WhatsApp", client.getId());
        } else if (message.getStaff() != null) {
            final Staff staff = message.getStaff();
            staff.disableWhatsAppNotifications();
            this.staffRepository.save(staff);
            logger.info("Disabled WhatsApp for staff {} because number is not on WhatsApp", staff.getId());
        }
    }
}
