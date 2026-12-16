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
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Business dates ("today" for a transaction, a due-date check, a submitted-on date) must come from
 * {@link DateUtils#getLocalDateOfTenant()}. {@code new LocalDate()} and {@code LocalDate.now()} use the server JVM's
 * zone, which for part of every day is on a different date from the tenant: a tenant ahead of UTC sees disbursements
 * and payments made "today" rejected as future-dated, and jobs skip what is due, every evening UTC.
 */
public class TenantDateUsageTest {

    private static final Pattern JVM_TODAY = Pattern.compile("new LocalDate\\(\\)|LocalDate\\.now\\(\\)");

    /** Files allowed to use the JVM date: DateUtils itself, and a parser that overwrites every field it takes. */
    private static final List<String> ALLOWED = Arrays.asList("infrastructure/core/service/DateUtils.java",
            "infrastructure/core/serialization/JsonParserHelper.java");

    @Test
    public void mainSourcesTakeTodayFromTheTenant() throws IOException {
        final Path root = Paths.get("src/main/java/org/apache/fineract");
        assertTrue("run from the fineract-provider directory", Files.isDirectory(root));

        final List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(p -> p.toString().endsWith(".java")).forEach(p -> {
                final String rel = root.relativize(p).toString().replace('\\', '/');
                if (ALLOWED.contains(rel)) { return; }
                try {
                    final List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
                    for (int i = 0; i < lines.size(); i++) {
                        if (JVM_TODAY.matcher(lines.get(i)).find()) {
                            offenders.add(rel + ":" + (i + 1));
                        }
                    }
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        assertTrue("Use DateUtils.getLocalDateOfTenant() instead of the JVM's date at: " + offenders, offenders.isEmpty());
    }
}
