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
package org.apache.fineract.infrastructure.bulkimport.populator.office;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

import org.apache.fineract.infrastructure.bulkimport.constants.OfficeConstants;
import org.apache.fineract.infrastructure.bulkimport.constants.TemplatePopulateImportConstants;
import org.apache.fineract.organisation.office.data.OfficeData;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Workbook;
import org.junit.Test;

/**
 * GET /offices/downloadtemplate (and the loan and savings templates) returned 500 under POI 5: writeFormula called
 * setCellType(FORMULA), which POI 5 rejects.
 */
public class OfficeWorkbookPopulatorTest {

    @Test
    public void templateWritesParentOfficeIdLookupFormulas() throws Exception {
        Workbook workbook = new HSSFWorkbook();

        new OfficeWorkbookPopulator(Arrays.asList(OfficeData.testInstance(1L, "Head Office"))).populate(workbook, "dd MMMM yyyy");

        Cell parentOfficeId = workbook.getSheet(TemplatePopulateImportConstants.OFFICE_SHEET_NAME).getRow(1)
                .getCell(OfficeConstants.PARENT_OFFICE_ID_COL);
        assertEquals(CellType.FORMULA, parentOfficeId.getCellType());
        assertEquals("IF(ISERROR(VLOOKUP($B2,$H$2:$I$2,2,FALSE)),\"\",(VLOOKUP($B2,$H$2:$I$2,2,FALSE)))",
                parentOfficeId.getCellFormula());

        // The resource streams the workbook back to the client.
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        assertTrue(out.size() > 0);
    }
}
