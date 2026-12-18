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
package org.apache.fineract.integrationtests.bulkimport.importhandler;

import static org.junit.Assert.assertEquals;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.Utils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Helpers for the import tests, which fill a template row from the template's own lookup sheets.
 * <ul>
 * <li>Optional lookup cells (client external id, minimum opening balance, lock-in period) are empty when the entity
 * has no value, so reading them unconditionally threw NullPointerException.</li>
 * <li>The tests used lookup row 1, i.e. whichever client the shared database lists first. That client may be pending
 * (created by another test), and the import then failed with "The Client with id `1` is not active".</li>
 * </ul>
 */
public final class ImportTestSheets {

    private ImportTestSheets() {}

    /**
     * A fresh JSON request spec for reading back what was imported: uploading a workbook leaves the test's own spec
     * with a multipart content type, which the read endpoints reject with 415.
     */
    public static RequestSpecification jsonSpec() {
        final RequestSpecification spec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        spec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        return spec;
    }

    /** The import history lists the import as started and ended today (the tenant's today). */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public static void assertImportedToday(final ResponseSpecification responseSpec,
            final String entityType, final String importId) {
        final List<Map> imports = Utils.performServerGet(jsonSpec(), responseSpec,
                "/fineract-provider/api/v1/imports?entityType=" + entityType + "&" + Utils.TENANT_IDENTIFIER, "");
        final Map imported = imports.stream().filter(i -> importId.equals(String.valueOf(i.get("importId")))).findFirst()
                .orElseThrow(() -> new AssertionError("import " + importId + " not listed for " + entityType));
        final LocalDate today = LocalDate.now(ZoneId.of(Utils.TENANT_TIME_ZONE));
        final List<Integer> expected = Arrays.asList(today.getYear(), today.getMonthValue(), today.getDayOfMonth());
        assertEquals(expected, imported.get("importTime"));
        assertEquals(expected, imported.get("endTime"));
    }

    /** A date as the API writes it. */
    public static List<Integer> date(final int year, final int month, final int day) {
        return Arrays.asList(year, month, day);
    }

    /** Finds the lookup row for an entity the test created; the templates list entities as {@code Name(id)}. */
    public static Row rowForId(final Sheet sheet, final int nameColumn, final Integer id) {
        final String suffix = "(" + id + ")";
        for (int r = 1; r <= sheet.getLastRowNum(); r++) {
            final Row row = sheet.getRow(r);
            final Cell name = row == null ? null : row.getCell(nameColumn);
            if (name != null && name.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                    && name.getStringCellValue().endsWith(suffix)) {
                return row;
            }
        }
        throw new AssertionError("No row in sheet " + sheet.getSheetName() + " for id " + id);
    }

    /**
     * Copies {@code source} into column {@code column} of {@code target}, keeping its type. An empty source empties
     * the target too, replacing any lookup formula the template put there: left in place, the server evaluates it and
     * can send half of a pair (a lock-in period without its frequency).
     */
    public static void copyCell(final Row target, final int column, final Cell source) {
        if (source == null) {
            target.createCell(column);
            return;
        }
        switch (source.getCellType()) {
            case STRING:
                target.createCell(column).setCellValue(source.getStringCellValue());
                break;
            case NUMERIC:
                target.createCell(column).setCellValue(source.getNumericCellValue());
                break;
            case BOOLEAN:
                target.createCell(column).setCellValue(source.getBooleanCellValue());
                break;
            default:
                // BLANK (or anything else): an empty cell, as in the source.
                target.createCell(column);
                break;
        }
    }
}
