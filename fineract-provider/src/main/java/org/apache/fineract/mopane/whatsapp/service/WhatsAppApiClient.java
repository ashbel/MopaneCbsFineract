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
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.apache.fineract.infrastructure.core.service.OutboundRestTemplates;
import org.apache.fineract.infrastructure.configuration.data.WhatsAppConfigurationData;
import org.apache.fineract.mopane.whatsapp.data.WhatsAppSendResult;
import org.apache.fineract.mopane.whatsapp.domain.WhatsAppOutboundMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

@Component
public class WhatsAppApiClient {

    private static final Logger logger = LoggerFactory.getLogger(WhatsAppApiClient.class);

    private final RestTemplate restTemplate = OutboundRestTemplates.withDefaultTimeouts();

    public WhatsAppSendResult sendTemplate(final WhatsAppConfigurationData config, final WhatsAppOutboundMessage message,
            final List<String> bodyParameters) {
        final String baseUrl = StringUtils.defaultIfEmpty(config.getGraphApiBaseUrl(), "https://graph.facebook.com");
        final String version = StringUtils.defaultIfEmpty(config.getGraphApiVersion(), "v21.0");
        final String url = trimSlash(baseUrl) + "/" + version + "/" + config.getPhoneNumberId() + "/messages";

        final JsonObject payload = buildTemplatePayload(message.getMobileNo(), message.getTemplateName(), message.getTemplateLanguage(),
                bodyParameters);

        final HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Authorization", "Bearer " + config.getAccessToken());
        final HttpEntity<String> entity = new HttpEntity<>(payload.toString(), headers);

        try {
            final ResponseEntity<String> response = this.restTemplate.postForEntity(url, entity, String.class);
            return parseSuccess(response.getBody());
        } catch (final HttpStatusCodeException e) {
            logger.warn("WhatsApp Graph API HTTP {}: {}", e.getStatusCode(), e.getResponseBodyAsString());
            return parseFailure(e.getResponseBodyAsString());
        } catch (final Exception e) {
            logger.warn("WhatsApp Graph API call failed: {}", e.getMessage());
            return WhatsAppSendResult.failure("TRANSPORT", e.getMessage());
        }
    }

    JsonObject buildTemplatePayload(final String to, final String templateName, final String language,
            final List<String> bodyParameters) {
        final JsonObject root = new JsonObject();
        root.addProperty("messaging_product", "whatsapp");
        root.addProperty("to", to);
        root.addProperty("type", "template");

        final JsonObject languageObj = new JsonObject();
        languageObj.addProperty("code", StringUtils.defaultIfEmpty(language, "en"));

        final JsonObject template = new JsonObject();
        template.addProperty("name", templateName);
        template.add("language", languageObj);

        if (bodyParameters != null && !bodyParameters.isEmpty()) {
            final JsonArray parameters = new JsonArray();
            for (final String value : bodyParameters) {
                final JsonObject param = new JsonObject();
                param.addProperty("type", "text");
                param.addProperty("text", value == null ? "" : value);
                parameters.add(param);
            }
            final JsonObject bodyComponent = new JsonObject();
            bodyComponent.addProperty("type", "body");
            bodyComponent.add("parameters", parameters);
            final JsonArray components = new JsonArray();
            components.add(bodyComponent);
            template.add("components", components);
        }
        root.add("template", template);
        return root;
    }

    List<String> bodyParametersFromPayload(final String payloadJson, final String templateParamKeys, final Map<String, Object> params) {
        final List<String> values = new ArrayList<>();
        if (StringUtils.isNotBlank(templateParamKeys)) {
            final String[] keys = templateParamKeys.split(",");
            for (final String rawKey : keys) {
                final String key = rawKey.trim();
                if (key.length() == 0) {
                    continue;
                }
                Object value = params == null ? null : params.get(key);
                if (value == null && payloadJson != null) {
                    try {
                        final JsonObject json = new JsonParser().parse(payloadJson).getAsJsonObject();
                        if (json.has(key) && !json.get(key).isJsonNull()) {
                            value = json.get(key).getAsString();
                        }
                    } catch (final Exception ignored) {
                    }
                }
                values.add(value == null ? "" : String.valueOf(value));
            }
        }
        return values;
    }

    private WhatsAppSendResult parseSuccess(final String body) {
        try {
            final JsonObject json = new JsonParser().parse(body).getAsJsonObject();
            if (json.has("messages") && json.get("messages").isJsonArray()) {
                final JsonArray messages = json.get("messages").getAsJsonArray();
                if (messages.size() > 0) {
                    final JsonObject first = messages.get(0).getAsJsonObject();
                    if (first.has("id")) {
                        return WhatsAppSendResult.success(first.get("id").getAsString());
                    }
                }
            }
            return WhatsAppSendResult.success(null);
        } catch (final Exception e) {
            return WhatsAppSendResult.success(null);
        }
    }

    private WhatsAppSendResult parseFailure(final String body) {
        if (StringUtils.isBlank(body)) {
            return WhatsAppSendResult.failure("UNKNOWN", "Empty error response from Meta");
        }
        try {
            final JsonElement root = new JsonParser().parse(body);
            if (root.isJsonObject() && root.getAsJsonObject().has("error")) {
                final JsonObject error = root.getAsJsonObject().get("error").getAsJsonObject();
                final String code = error.has("code") ? error.get("code").getAsString() : "UNKNOWN";
                final String message = error.has("message") ? error.get("message").getAsString() : body;
                return WhatsAppSendResult.failure(code, message);
            }
        } catch (final Exception ignored) {
        }
        return WhatsAppSendResult.failure("UNKNOWN", body);
    }

    private String trimSlash(final String value) {
        if (value.endsWith("/")) {
            return value.substring(0, value.length() - 1);
        }
        return value;
    }
}
