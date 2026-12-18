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
package org.apache.fineract.integrationtests;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.TaxComponentHelper;
import org.apache.fineract.integrationtests.common.TaxGroupHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.Gson;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Updates that add an audited child row to an existing tax component or tax
 * group. Under EclipseLink the child is inserted by a cascaded merge, which
 * used to drop the values @PrePersist set and fail with "Column 'createdby_id'
 * cannot be null" (m_tax_component_history, m_tax_group_mappings).
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class TaxHistoryAndMappingIntegrationTest {

    private static final String COMPONENTS = "/fineract-provider/api/v1/taxes/component/";
    private static final String GROUPS = "/fineract-provider/api/v1/taxes/group/";

    private RequestSpecification requestSpec;
    private ResponseSpecification ok;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.ok = new ResponseSpecBuilder().expectStatusCode(200).build();
    }

    @Test
    public void changingAComponentPercentageRecordsTheOldRateInItsHistory() {
        final Integer componentId = TaxComponentHelper.createTaxComponent(this.requestSpec, this.ok, "10", null);

        Utils.performServerPut(this.requestSpec, this.ok, COMPONENTS + componentId + "?" + Utils.TENANT_IDENTIFIER,
                json("percentage", "12", "startDate", "01 January 2031"), "changes");

        final Map component = Utils.performServerGet(this.requestSpec, this.ok, COMPONENTS + componentId + "?" + Utils.TENANT_IDENTIFIER,
                "");
        assertEquals(12.0f, ((Number) component.get("percentage")).floatValue(), 0.0f);
        assertEquals(Arrays.asList(2031, 1, 1), component.get("startDate"));
        final List<Map> history = (List<Map>) component.get("taxComponentHistories");
        assertEquals(1, history.size());
        assertEquals(10.0f, ((Number) history.get(0).get("percentage")).floatValue(), 0.0f);
        assertEquals(Arrays.asList(2013, 1, 1), history.get(0).get("startDate"));
        assertEquals(Arrays.asList(2031, 1, 1), history.get(0).get("endDate"));
    }

    @Test
    public void addingAComponentToAnExistingGroupCreatesItsMapping() {
        final Integer firstId = TaxComponentHelper.createTaxComponent(this.requestSpec, this.ok, "10", null);
        final Integer secondId = TaxComponentHelper.createTaxComponent(this.requestSpec, this.ok, "5", null);
        final Integer groupId = TaxGroupHelper.createTaxGroup(this.requestSpec, this.ok, Collections.singletonList(firstId));

        final Map added = new HashMap();
        added.put("taxComponentId", secondId);
        added.put("startDate", "01 January 2030");
        Utils.performServerPut(this.requestSpec, this.ok, GROUPS + groupId + "?" + Utils.TENANT_IDENTIFIER,
                json("taxComponents", Collections.singletonList(added)), "changes");

        final List<Map> associations = Utils.performServerGet(this.requestSpec, this.ok,
                GROUPS + groupId + "?" + Utils.TENANT_IDENTIFIER, "taxAssociations");
        assertEquals(2, associations.size());
        final Map first = associationOf(associations, firstId);
        assertEquals(Arrays.asList(2013, 1, 1), first.get("startDate"));
        assertNull(first.get("endDate"));
        final Map second = associationOf(associations, secondId);
        assertEquals(Arrays.asList(2030, 1, 1), second.get("startDate"));
        assertNull(second.get("endDate"));
    }

    private static Map associationOf(final List<Map> associations, final Integer componentId) {
        for (final Map association : associations) {
            if (componentId.equals(((Map) association.get("taxComponent")).get("id"))) {
                return association;
            }
        }
        throw new AssertionError("no association for tax component " + componentId + " in " + associations);
    }

    private static String json(final Object... namesAndValues) {
        final Map map = new HashMap();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            map.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        map.put("dateFormat", "dd MMMM yyyy");
        map.put("locale", "en");
        return new Gson().toJson(map);
    }
}
