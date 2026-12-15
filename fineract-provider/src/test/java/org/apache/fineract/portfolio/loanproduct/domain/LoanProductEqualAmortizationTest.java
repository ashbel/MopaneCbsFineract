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
package org.apache.fineract.portfolio.loanproduct.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;

import org.apache.fineract.infrastructure.core.api.JsonCommand;
import org.apache.fineract.infrastructure.core.serialization.FromJsonHelper;
import org.apache.fineract.portfolio.loanaccount.loanschedule.domain.AprCalculator;
import org.apache.fineract.portfolio.loanproduct.LoanProductConstants;
import org.junit.Test;

/**
 * Guards the single mapping of {@code m_product_loan.is_equal_amortization}. It used to be mapped both on
 * {@link LoanProduct} and on the embedded {@link LoanProductRelatedDetail}, which made EclipseLink emit the column twice
 * in the INSERT and broke {@code POST /loanproducts}.
 */
public class LoanProductEqualAmortizationTest {

    private static final FromJsonHelper JSON = new FromJsonHelper();

    @Test
    public void assembleFromJsonCarriesEqualAmortizationTrue() {
        LoanProduct product = assemble(", \"isEqualAmortization\": true");

        assertTrue(product.isEqualAmortization());
        assertTrue(product.getLoanProductRelatedDetail().isEqualAmortization());
    }

    @Test
    public void assembleFromJsonCarriesEqualAmortizationFalse() {
        LoanProduct product = assemble(", \"isEqualAmortization\": false");

        assertFalse(product.isEqualAmortization());
        assertFalse(product.getLoanProductRelatedDetail().isEqualAmortization());
    }

    @Test
    public void assembleFromJsonDefaultsEqualAmortizationToFalse() {
        LoanProduct product = assemble("");

        assertFalse(product.isEqualAmortization());
        assertFalse(product.getLoanProductRelatedDetail().isEqualAmortization());
    }

    @Test
    public void updateReportsAndAppliesEqualAmortizationChange() {
        LoanProduct product = assemble(", \"isEqualAmortization\": false");

        Map<String, Object> changes = product.update(command("{\"locale\": \"en\", \"isEqualAmortization\": true}"),
                new AprCalculator(), null);

        assertEquals(Boolean.TRUE, changes.get(LoanProductConstants.isEqualAmortizationParam));
        assertTrue(product.isEqualAmortization());
        assertTrue(product.getLoanProductRelatedDetail().isEqualAmortization());
    }

    @Test
    public void updateWithSameValueReportsNoEqualAmortizationChange() {
        LoanProduct product = assemble(", \"isEqualAmortization\": true");

        Map<String, Object> changes = product.update(command("{\"locale\": \"en\", \"isEqualAmortization\": true}"),
                new AprCalculator(), null);

        assertFalse(changes.containsKey(LoanProductConstants.isEqualAmortizationParam));
        assertTrue(product.isEqualAmortization());
    }

    @Test
    public void setterWritesThroughToRelatedDetail() {
        LoanProduct product = assemble("");

        product.setEqualAmortization(true);

        assertTrue(product.getLoanProductRelatedDetail().isEqualAmortization());
    }

    @Test
    public void noColumnIsMappedTwiceOnLoanProductTable() {
        Map<String, List<String>> owners = new HashMap<>();
        collectColumns(LoanProduct.class, "LoanProduct", owners);

        for (Map.Entry<String, List<String>> entry : owners.entrySet()) {
            assertEquals("column " + entry.getKey() + " is mapped by " + entry.getValue(), 1, entry.getValue().size());
        }
        assertEquals(1, owners.get("is_equal_amortization").size());
    }

    private static void collectColumns(Class<?> type, String path, Map<String, List<String>> owners) {
        for (Field field : type.getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null && !column.name().isEmpty() && column.insertable()) {
                owners.computeIfAbsent(column.name().toLowerCase(), k -> new ArrayList<>()).add(path + "." + field.getName());
            }
            if (field.isAnnotationPresent(Embedded.class)) {
                collectColumns(field.getType(), path + "." + field.getName(), owners);
            }
        }
    }

    private static LoanProduct assemble(String extraJson) {
        String json = "{\"locale\": \"en\", \"dateFormat\": \"dd MMMM yyyy\", \"name\": \"Equal amortization product\","
                + " \"shortName\": \"EQA\", \"currencyCode\": \"USD\", \"digitsAfterDecimal\": 2, \"inMultiplesOf\": 0,"
                + " \"principal\": 1000, \"numberOfRepayments\": 12, \"repaymentEvery\": 1, \"repaymentFrequencyType\": 2,"
                + " \"interestRatePerPeriod\": 2, \"interestRateFrequencyType\": 2, \"amortizationType\": 1, \"interestType\": 0,"
                + " \"interestCalculationPeriodType\": 1, \"daysInMonthType\": 1, \"daysInYearType\": 1, \"accountingRule\": 1"
                + extraJson + "}";
        return LoanProduct.assembleFromJson(null, null, new ArrayList<>(), command(json), new AprCalculator(), null);
    }

    private static JsonCommand command(String json) {
        return JsonCommand.from(json, JSON.parse(json), JSON, null, null, null, null, null, null, null, null, null, null, null,
                null);
    }
}
