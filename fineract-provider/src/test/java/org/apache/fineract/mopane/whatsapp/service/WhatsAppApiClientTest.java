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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.google.gson.JsonObject;

public class WhatsAppApiClientTest {

    private final WhatsAppApiClient apiClient = new WhatsAppApiClient();

    @Test
    public void templatePayloadContainsRecipientAndBodyParameters() {
        final JsonObject payload = this.apiClient.buildTemplatePayload("263771234567", "loan_repayment", "en",
                Arrays.asList("Jane Client", "50.00"));
        assertEquals("whatsapp", payload.get("messaging_product").getAsString());
        assertEquals("263771234567", payload.get("to").getAsString());
        assertEquals("template", payload.get("type").getAsString());
        final JsonObject template = payload.get("template").getAsJsonObject();
        assertEquals("loan_repayment", template.get("name").getAsString());
        assertEquals("en", template.get("language").getAsJsonObject().get("code").getAsString());
        assertEquals(2, template.get("components").getAsJsonArray().get(0).getAsJsonObject().get("parameters").getAsJsonArray().size());
    }

    @Test
    public void bodyParametersFollowConfiguredKeyOrder() {
        final Map<String, Object> params = new HashMap<>();
        params.put("FullName", "Jane Client");
        params.put("repaymentAmount", "50.00");
        params.put("LoanAccountId", "000000001");
        final List<String> values = this.apiClient.bodyParametersFromPayload(null, "FullName,repaymentAmount,LoanAccountId", params);
        assertEquals(Arrays.asList("Jane Client", "50.00", "000000001"), values);
        assertTrue(this.apiClient.bodyParametersFromPayload(null, "", params).isEmpty());
    }
}
