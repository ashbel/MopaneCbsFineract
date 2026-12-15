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
package org.apache.fineract.portfolio.interestratechart;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.apache.fineract.portfolio.interestratechart.service.InterestRateChartReadPlatformServiceImpl;
import org.apache.fineract.portfolio.savings.service.DepositAccountInterestRateChartReadPlatformServiceImpl;
import org.h2.tools.SimpleResultSet;
import org.junit.Test;
import org.springframework.jdbc.core.ResultSetExtractor;

/**
 * The chart extractors used to step back with {@code ResultSet.previous()}, which MySQL
 * Connector/J 5.1 tolerated on forward-only result sets and Connector/J 8 rejects, so every
 * fixed/recurring deposit account and product read returned 500. These tests feed the
 * extractors an H2 {@link SimpleResultSet}, which is also forward-only and rejects
 * {@code previous()}, and check charts, slabs and incentives are grouped as before.
 */
public class InterestRateChartExtractorsForwardOnlyTest {

    private static final String[] COMMON = { "ircId", "ircName", "ircDescription", "ircFromDate", "ircEndDate",
            "isPrimaryGroupingByAmount", "ircdId", "ircdDescription", "ircdPeriodTypeId", "ircdFromPeriod", "ircdToPeriod",
            "ircdAmountRangeFrom", "ircdAmountRangeTo", "ircdAnnualInterestRate", "currencyCode", "currencyName",
            "currencyNameCode", "currencyDisplaySymbol", "currencyDigits", "inMultiplesOf", "iriId", "entityType",
            "attributeName", "conditionType", "attributeValue", "incentiveType", "amount", "attributeValueDesc" };

    /** chart id, slab id (null = no slab), incentive id (null = no incentive). */
    private static final Long[][] ROWS = { //
            { 1L, 10L, 100L }, { 1L, 10L, 101L }, // chart 1, slab 10 with two incentives
            { 1L, 11L, null }, // chart 1, slab 11 without incentives
            { 2L, 20L, 200L }, // chart 2, one slab, one incentive
            { 3L, null, null } }; // chart 3 without slabs

    @Test
    public void depositAccountChartsAreReadForwardOnly() throws Exception {
        final Collection<?> charts = extract(DepositAccountInterestRateChartReadPlatformServiceImpl.class,
                "DepositAccountInterestRateChartExtractor", "accountId", "accountNumber");
        assertGrouping(charts);
    }

    @Test
    public void productChartsAreReadForwardOnly() throws Exception {
        final Collection<?> charts = extract(InterestRateChartReadPlatformServiceImpl.class, "InterestRateChartExtractor",
                "savingsProductId", "savingsProductName");
        assertGrouping(charts);
    }

    private static void assertGrouping(final Collection<?> charts) throws Exception {
        assertEquals(3, charts.size());
        final List<?> chartList = new ArrayList<>(charts);

        final List<?> slabs1 = list(chartList.get(0), "chartSlabs");
        assertEquals(2, slabs1.size());
        assertEquals(2, list(slabs1.get(0), "incentives").size());
        assertNull(field(slabs1.get(1), "incentives"));

        final List<?> slabs2 = list(chartList.get(1), "chartSlabs");
        assertEquals(1, slabs2.size());
        assertEquals(1, list(slabs2.get(0), "incentives").size());

        final Object slabs3 = field(chartList.get(2), "chartSlabs");
        assertEquals(0, slabs3 == null ? 0 : ((Collection<?>) slabs3).size());
    }

    @SuppressWarnings("unchecked")
    private static Collection<?> extract(final Class<?> service, final String extractorName, final String ownerIdColumn,
            final String ownerNameColumn) throws Exception {
        Class<?> extractorClass = null;
        for (final Class<?> nested : service.getDeclaredClasses()) {
            if (nested.getSimpleName().equals(extractorName)) {
                extractorClass = nested;
            }
        }
        final Constructor<?> constructor = extractorClass.getDeclaredConstructor();
        constructor.setAccessible(true);
        final ResultSetExtractor<Collection<?>> extractor = (ResultSetExtractor<Collection<?>>) constructor.newInstance();
        return extractor.extractData(rows(ownerIdColumn, ownerNameColumn));
    }

    private static ResultSet rows(final String ownerIdColumn, final String ownerNameColumn) {
        final SimpleResultSet rs = new SimpleResultSet();
        for (final String column : COMMON) {
            rs.addColumn(column, Types.VARCHAR, 0, 0);
        }
        rs.addColumn(ownerIdColumn, Types.BIGINT, 0, 0);
        rs.addColumn(ownerNameColumn, Types.VARCHAR, 0, 0);
        final Date from = Date.valueOf("2026-01-01");
        for (final Long[] row : ROWS) {
            final Long slab = row[1];
            final Long incentive = row[2];
            rs.addRow(row[0], "Chart " + row[0], "desc", from, null, Boolean.FALSE, //
                    slab, slab == null ? null : "slab", slab == null ? null : 2, slab == null ? null : 1,
                    slab == null ? null : 12, null, null, slab == null ? null : new BigDecimal("5.0"), //
                    "USD", "US Dollar", "currency.USD", "$", 2, 0, //
                    incentive, incentive == null ? null : 1, incentive == null ? null : 2, incentive == null ? null : 2,
                    incentive == null ? null : "11", incentive == null ? null : 2,
                    incentive == null ? null : new BigDecimal("1.0"), null, //
                    7L, "000000007");
        }
        return rs;
    }

    private static List<?> list(final Object target, final String name) throws Exception {
        return new ArrayList<>((Collection<?>) field(target, name));
    }

    private static Object field(final Object target, final String name) throws Exception {
        final Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }
}
