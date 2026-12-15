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
package org.apache.fineract.infrastructure.hooks.processor;

import static org.apache.fineract.infrastructure.hooks.api.HookApiConstants.apiKeyName;
import static org.apache.fineract.infrastructure.hooks.api.HookApiConstants.contentTypeName;
import static org.apache.fineract.infrastructure.hooks.api.HookApiConstants.payloadURLName;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.apache.fineract.infrastructure.core.service.FineractBaseUrlProvider;
import org.apache.fineract.infrastructure.hooks.domain.Hook;
import org.apache.fineract.infrastructure.hooks.domain.HookConfiguration;
import org.apache.fineract.infrastructure.hooks.domain.HookConfigurationRepository;
import org.apache.fineract.infrastructure.hooks.processor.data.SmsProviderData;
import org.apache.fineract.portfolio.client.domain.Client;
import org.apache.fineract.portfolio.client.domain.ClientRepositoryWrapper;
import org.apache.fineract.template.domain.Template;
import org.apache.fineract.template.service.TemplateMergeService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import com.google.gson.JsonObject;

/**
 * The hook processors must send the configured {@code fineract.base-url}, not the old
 * {@code baseUrl} system property that the first HTTP request used to set.
 */
public class HookProcessorBaseUrlTest {

    private static final String CONFIGURED = "https://cbs.example.com/fineract-provider/api/v1/";
    private static final String ATTACKER = "https://attacker.example/fineract-provider/api/v1/";

    private final HookHttpClient hookHttpClient = mock(HookHttpClient.class);
    private final FineractBaseUrlProvider configured = new FineractBaseUrlProvider(CONFIGURED);

    @Before
    public void plantLegacySystemProperty() {
        // what the old filters would have stored after an attacker's first request
        System.setProperty("baseUrl", ATTACKER);
    }

    @After
    public void clearLegacySystemProperty() {
        System.clearProperty("baseUrl");
    }

    @Test
    public void webHookSendsConfiguredUrlForJson() {
        new WebHookProcessor(this.hookHttpClient, this.configured).process(webHook("json"), null, "{\"a\":1}", "CLIENT", "CREATE",
                "default", "token");

        verify(this.hookHttpClient).sendJsonRequest(eq("https://receiver.example/hook"), eq("CLIENT"), eq("CREATE"), eq("default"),
                eq(CONFIGURED), any(JsonObject.class));
    }

    @Test
    public void webHookSendsConfiguredUrlForForm() {
        new WebHookProcessor(this.hookHttpClient, this.configured).process(webHook("form"), null, "{\"a\":\"1\"}", "CLIENT", "CREATE",
                "default", "token");

        verify(this.hookHttpClient).sendFormRequest(eq("https://receiver.example/hook"), eq("CLIENT"), eq("CREATE"), eq("default"),
                eq(CONFIGURED), anyMap());
    }

    @Test
    public void webHookFailsClearlyWhenBaseUrlIsNotConfigured() {
        try {
            new WebHookProcessor(this.hookHttpClient, new FineractBaseUrlProvider("")).process(webHook("json"), null, "{}", "CLIENT",
                    "CREATE", "default", "token");
            fail("expected IllegalStateException");
        } catch (final IllegalStateException expected) {
            // no fallback to the request-derived system property
        }
        verifyNoInteractions(this.hookHttpClient);
    }

    @Test
    public void twilioHookRegistersWithConfiguredEndpoint() {
        final HookConfigurationRepository repository = mock(HookConfigurationRepository.class);
        final Hook hook = smsHook();
        when(repository.findOneByHookIdAndFieldName(5L, apiKeyName)).thenReturn(null);
        when(this.hookHttpClient.sendSmsBridgeConfigRequest(anyString(), any(SmsProviderData.class))).thenReturn("");

        new TwilioHookProcessor(repository, mock(TemplateMergeService.class), mock(ClientRepositoryWrapper.class), this.hookHttpClient,
                this.configured).process(hook, null, "{}", "CLIENT", "CREATE", "default", "token");

        final ArgumentCaptor<SmsProviderData> sent = ArgumentCaptor.forClass(SmsProviderData.class);
        verify(this.hookHttpClient).sendSmsBridgeConfigRequest(eq("https://bridge.example"), sent.capture());
        assertEquals(CONFIGURED, sent.getValue().getEndpoint());
        verify(this.hookHttpClient, never()).sendSmsBridgeRequest(anyString(), anyString(), anyString(), anyString(), anyString(),
                any(JsonObject.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void twilioTemplateGetsConfiguredBaseUri() throws Exception {
        final HookConfigurationRepository repository = mock(HookConfigurationRepository.class);
        final TemplateMergeService templates = mock(TemplateMergeService.class);
        final ClientRepositoryWrapper clients = mock(ClientRepositoryWrapper.class);
        final Client client = mock(Client.class);
        final Template template = mock(Template.class);
        final Hook hook = smsHook();
        when(hook.getUgdTemplate()).thenReturn(template);
        when(repository.findOneByHookIdAndFieldName(5L, apiKeyName)).thenReturn("api-key");
        when(clients.findOneWithNotFoundDetection(7L)).thenReturn(client);
        when(client.mobileNo()).thenReturn("+263770000000");
        when(templates.compile(eq(template), anyMap())).thenReturn("hello");

        new TwilioHookProcessor(repository, templates, clients, this.hookHttpClient, this.configured).process(hook, null,
                "{\"clientId\":7}", "CLIENT", "CREATE", "default", "token");

        final ArgumentCaptor<Map<String, Object>> scopes = ArgumentCaptor.forClass(Map.class);
        verify(templates).compile(eq(template), scopes.capture());
        assertEquals(CONFIGURED, scopes.getValue().get("BASE_URI"));
        verify(this.hookHttpClient).sendSmsBridgeRequest(eq("https://bridge.example"), eq("sms"), eq("send"), eq("default"),
                eq("api-key"), any(JsonObject.class));
    }

    private static Hook webHook(final String contentType) {
        final Set<HookConfiguration> config = new HashSet<>();
        config.add(HookConfiguration.createNewWithoutHook("string", payloadURLName, "https://receiver.example/hook"));
        config.add(HookConfiguration.createNewWithoutHook("string", contentTypeName, contentType));
        final Hook hook = mock(Hook.class);
        when(hook.getHookConfig()).thenReturn(config);
        return hook;
    }

    private static Hook smsHook() {
        final Set<HookConfiguration> config = new HashSet<>();
        config.add(HookConfiguration.createNewWithoutHook("string", payloadURLName, "https://bridge.example"));
        final Hook hook = mock(Hook.class);
        when(hook.getHookConfig()).thenReturn(config);
        when(hook.getId()).thenReturn(5L);
        return hook;
    }
}
