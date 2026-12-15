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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.apache.commons.lang3.StringUtils;
import org.apache.fineract.infrastructure.configuration.data.WhatsAppConfigurationData;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppMessageStatusType;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppOutboundMessage;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppOutboundMessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

@Service
public class WhatsAppWebhookService {

    private static final Logger logger = LoggerFactory.getLogger(WhatsAppWebhookService.class);

    private final WhatsAppMessageService messageService;
    private final WhatsAppOutboundMessageRepository outboundMessageRepository;

    @Autowired
    public WhatsAppWebhookService(final WhatsAppMessageService messageService,
            final WhatsAppOutboundMessageRepository outboundMessageRepository) {
        this.messageService = messageService;
        this.outboundMessageRepository = outboundMessageRepository;
    }

    public String verifySubscription(final String mode, final String verifyToken, final String challenge) {
        final WhatsAppConfigurationData config = this.messageService.loadConfig();
        if (config == null || StringUtils.isBlank(config.getWebhookVerifyToken())) {
            return null;
        }
        if ("subscribe".equals(mode) && config.getWebhookVerifyToken().equals(verifyToken)) {
            return challenge;
        }
        return null;
    }

    public boolean isValidSignature(final String payload, final String signatureHeader) {
        final WhatsAppConfigurationData config = this.messageService.loadConfig();
        if (config == null || StringUtils.isBlank(config.getAppSecret())) {
            logger.warn("WhatsApp webhook rejected: app_secret is not configured");
            return false;
        }
        if (StringUtils.isBlank(signatureHeader) || !signatureHeader.startsWith("sha256=")) {
            return false;
        }
        try {
            final Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(config.getAppSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            final byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            final String expected = "sha256=" + toHex(digest);
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signatureHeader.getBytes(StandardCharsets.UTF_8));
        } catch (final Exception e) {
            logger.warn("WhatsApp webhook signature validation failed: {}", e.getMessage());
            return false;
        }
    }

    @Transactional
    public void handlePayload(final String payload) {
        if (StringUtils.isBlank(payload)) {
            return;
        }
        final JsonElement rootElement = new JsonParser().parse(payload);
        if (!rootElement.isJsonObject()) {
            return;
        }
        final JsonObject root = rootElement.getAsJsonObject();
        if (!root.has("entry") || !root.get("entry").isJsonArray()) {
            return;
        }
        final JsonArray entries = root.get("entry").getAsJsonArray();
        for (final JsonElement entryElement : entries) {
            final JsonObject entry = entryElement.getAsJsonObject();
            if (!entry.has("changes") || !entry.get("changes").isJsonArray()) {
                continue;
            }
            final JsonArray changes = entry.get("changes").getAsJsonArray();
            for (final JsonElement changeElement : changes) {
                final JsonObject change = changeElement.getAsJsonObject();
                if (!change.has("value") || !change.get("value").isJsonObject()) {
                    continue;
                }
                final JsonObject value = change.get("value").getAsJsonObject();
                processStatuses(value);
                processInboundMessages(value);
            }
        }
    }

    private void processStatuses(final JsonObject value) {
        if (!value.has("statuses") || !value.get("statuses").isJsonArray()) {
            return;
        }
        final JsonArray statuses = value.get("statuses").getAsJsonArray();
        for (final JsonElement statusElement : statuses) {
            final JsonObject statusObj = statusElement.getAsJsonObject();
            if (!statusObj.has("id")) {
                continue;
            }
            final String wamid = statusObj.get("id").getAsString();
            final String status = statusObj.has("status") ? statusObj.get("status").getAsString() : null;
            final WhatsAppMessageStatusType mapped = WhatsAppMessageStatusType.fromWebhookStatus(status);
            String errorCode = null;
            String errorMessage = null;
            if (statusObj.has("errors") && statusObj.get("errors").isJsonArray() && statusObj.get("errors").getAsJsonArray().size() > 0) {
                final JsonObject error = statusObj.get("errors").getAsJsonArray().get(0).getAsJsonObject();
                errorCode = error.has("code") ? error.get("code").getAsString() : null;
                errorMessage = error.has("title") ? error.get("title").getAsString()
                        : (error.has("message") ? error.get("message").getAsString() : null);
            }
            final WhatsAppOutboundMessage message = this.outboundMessageRepository.findByWamid(wamid);
            if (message == null) {
                logger.debug("WhatsApp webhook status for unknown wamid {}", wamid);
                continue;
            }
            message.applyWebhookStatus(mapped, errorCode, errorMessage);
            this.outboundMessageRepository.save(message);
        }
    }

    private void processInboundMessages(final JsonObject value) {
        if (!value.has("messages") || !value.get("messages").isJsonArray()) {
            return;
        }
        // Inbound client messages are accepted so Meta retries stop. Two-way handling is a later increment.
        logger.info("Received {} inbound WhatsApp message(s); two-way handling is not enabled yet",
                value.get("messages").getAsJsonArray().size());
    }

    private String toHex(final byte[] bytes) {
        final StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (final byte b : bytes) {
            builder.append(String.format("%02x", b));
        }
        return builder.toString();
    }
}
