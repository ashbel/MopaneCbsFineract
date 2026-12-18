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
package org.apache.fineract.infrastructure.core.service;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Joda-Time is being replaced with java.time one package at a time (assessment section 14.3). Once a package has moved,
 * it must not use Joda again. Add a package (or a single file, for a package that is only partly moved) here when it moves.
 */
public class JodaFreePackagesTest {

    private static final List<String> MIGRATED = Arrays.asList("organisation/staff", "organisation/office", "infrastructure/hooks",
            "infrastructure/survey", "spm", "adhocquery", "organisation/teller", "infrastructure/dataqueries",
            "accounting/provisioning", "infrastructure/campaigns", "infrastructure/reportmailingjob",
            "organisation/provisioning", "infrastructure/core/domain/AbstractAuditableCustom.java",
            "infrastructure/core/domain/FineractAuditingEntityListener.java", "portfolio/shareproducts", "portfolio/shareaccounts",
            "commands", "portfolio/note", "infrastructure/security", "notification", "accounting/closure", "accounting/accrual",
            "portfolio/tax", "portfolio/floatingrates", "portfolio/search", "accounting/journalentry",
            "portfolio/charge", "portfolio/meeting");

    @Test
    public void migratedPackagesDoNotUseJoda() throws IOException {
        final Path root = Paths.get("src/main/java/org/apache/fineract");
        assertTrue("run from the fineract-provider directory", Files.isDirectory(root));

        final List<String> offenders = new ArrayList<>();
        for (final String pkg : MIGRATED) {
            final Path dir = root.resolve(pkg);
            assertTrue("no such package or file: " + pkg, Files.exists(dir));
            try (Stream<Path> files = Files.walk(dir)) {
                files.filter(p -> p.toString().endsWith(".java")).forEach(p -> {
                    try {
                        if (new String(Files.readAllBytes(p), StandardCharsets.UTF_8).contains("org.joda.time")) {
                            offenders.add(root.relativize(p).toString());
                        }
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                });
            }
        }
        assertTrue("These files in migrated packages use Joda-Time again: " + offenders, offenders.isEmpty());
    }
}
