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
package org.apache.fineract.infrastructure.bulkimport.service;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.apache.fineract.infrastructure.bulkimport.data.BulkImportEvent;
import org.apache.fineract.infrastructure.bulkimport.data.Count;
import org.apache.fineract.infrastructure.bulkimport.data.GlobalEntityType;
import org.apache.fineract.infrastructure.bulkimport.domain.ImportDocument;
import org.apache.fineract.infrastructure.bulkimport.domain.ImportDocumentRepository;
import org.apache.fineract.infrastructure.bulkimport.importhandler.ImportHandler;
import org.apache.fineract.infrastructure.core.domain.FineractPlatformTenant;
import org.apache.fineract.infrastructure.documentmanagement.domain.Document;
import org.apache.fineract.infrastructure.documentmanagement.service.DocumentWritePlatformService;
import org.apache.fineract.infrastructure.security.service.TenantDetailsService;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.junit.After;
import org.junit.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Imports run on an event thread. They used to get the uploader's login by switching SecurityContextHolder to
 * MODE_INHERITABLETHREADLOCAL on every upload, which replaced the holder for the whole JVM: the upload itself then
 * failed with 401 and every later request with 403. The event now carries the login instead.
 */
public class BulkImportEventListenerTest {

    @After
    public void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    public void importRunsAsTheUploaderAndLeavesTheThreadClean() throws Exception {
        final Authentication uploader = new UsernamePasswordAuthenticationToken("mifos", null);
        final AtomicReference<Authentication> seenByHandler = new AtomicReference<>();
        final ImportHandler handler = (workbook, locale, dateFormat) -> {
            seenByHandler.set(SecurityContextHolder.getContext().getAuthentication());
            return Count.instance(1, 0);
        };

        listener(handler).onApplicationEvent(BulkImportEvent.instance("default", new HSSFWorkbook(), 7L, "en", "dd MMMM yyyy", uploader));

        assertSame(uploader, seenByHandler.get());
        assertNull("the event thread must not keep the uploader's login", SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    public void noMainCodeReplacesTheSecurityContextHolderStrategy() throws IOException {
        final Path main = Paths.get("src/main/java");
        assertTrue("run from the fineract-provider directory", Files.isDirectory(main));
        try (Stream<Path> sources = Files.walk(main)) {
            sources.filter(path -> path.toString().endsWith(".java")).forEach(path -> {
                try {
                    final String source = new String(Files.readAllBytes(path), "UTF-8");
                    assertTrue(path + " calls SecurityContextHolder.setStrategyName, which logs out every request",
                            !source.contains("SecurityContextHolder.setStrategyName("));
                } catch (final IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }

    private static BulkImportEventListener listener(final ImportHandler handler) {
        final TenantDetailsService tenants = mock(TenantDetailsService.class);
        final FineractPlatformTenant tenant = mock(FineractPlatformTenant.class);
        when(tenant.getTimezoneId()).thenReturn("UTC");
        when(tenants.loadTenantById("default")).thenReturn(tenant);

        final Document document = mock(Document.class);
        when(document.getFileName()).thenReturn("Office.xls");
        final ImportDocument importDocument = mock(ImportDocument.class);
        when(importDocument.getEntityType()).thenReturn(GlobalEntityType.OFFICES.getValue());
        when(importDocument.getDocument()).thenReturn(document);
        final ImportDocumentRepository imports = mock(ImportDocumentRepository.class);
        when(imports.findById(7L)).thenReturn(Optional.of(importDocument));

        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(anyString(), any(Class.class))).thenReturn(handler);

        return new BulkImportEventListener(tenants, context, imports, mock(DocumentWritePlatformService.class));
    }
}
