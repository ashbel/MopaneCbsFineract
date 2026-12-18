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
package org.apache.fineract.infrastructure.bulkimport.populator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;

import org.apache.fineract.infrastructure.core.service.DateUtils;
import org.apache.fineract.portfolio.client.data.ClientData;
import org.apache.fineract.portfolio.group.data.GroupGeneralData;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.junit.Test;

/**
 * GET /loans/downloadtemplate and /savingsaccounts/downloadtemplate returned 500 once the tenant had any pending group:
 * the client and group lookup table read every group's activation date, which a pending group does not have yet.
 */
public class ClientAndGroupDateLookupTableTest {

    private static final int NAME_COL = 0;
    private static final int ACTIVATION_DATE_COL = 1;

    /** Exposes the protected method under test. */
    private static final class Populator extends AbstractWorkbookPopulator {

        @Override
        public void populate(final Workbook workbook, final String dateFormat) {}

        void lookupTable(final Sheet sheet, final java.util.List<GroupGeneralData> groups) {
            setClientAndGroupDateLookupTable(sheet, Collections.<ClientData>emptyList(), groups, NAME_COL, ACTIVATION_DATE_COL,
                    false, "dd MMMM yyyy");
        }
    }

    @Test
    public void pendingGroupIsListedWithoutAnActivationDate() throws Exception {
        try (Workbook workbook = new HSSFWorkbook()) {
            final Sheet sheet = workbook.createSheet("Loans");
            final GroupGeneralData pending = GroupGeneralData.lookup(1L, "000000001", "Pending group");
            final GroupGeneralData active = GroupGeneralData.importInstance("Active group", null, LocalDate.of(2017, 5, 13), null, null,
                    null, null, null, null, null, null, null);

            new Populator().lookupTable(sheet, Arrays.asList(pending, active));

            assertEquals("Pending group", sheet.getRow(1).getCell(NAME_COL).getStringCellValue());
            assertNull(sheet.getRow(1).getCell(ACTIVATION_DATE_COL));
            assertEquals("Active group", sheet.getRow(2).getCell(NAME_COL).getStringCellValue());
            assertEquals(DateUtils.toDateAtStartOfDay(LocalDate.of(2017, 5, 13)), sheet.getRow(2).getCell(ACTIVATION_DATE_COL).getDateCellValue());
        }
    }
}
