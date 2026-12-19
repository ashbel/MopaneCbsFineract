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
import java.util.List;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Joda-Time has been replaced with java.time (assessment section 14.3) and is no longer a dependency of the platform:
 * only tests keep it, to check that dates are still read and written as Joda did. The platform's code must not use it
 * again, nor bring it back as a dependency.
 */
public class JodaFreePackagesTest {

    @Test
    public void platformCodeDoesNotUseJoda() throws IOException {
        final Path root = Paths.get("src/main");
        assertTrue("run from the fineract-provider directory", Files.isDirectory(root));
        final List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".java") || p.toString().endsWith(".xml")
                    || p.toString().endsWith(".properties")).forEach(p -> {
                        try {
                            final String source = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                            if (source.contains("org.joda")) {
                                offenders.add(root.relativize(p).toString());
                            }
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    });
        }
        assertTrue("These files use Joda-Time again; use java.time (and UserDatePattern for patterns clients send): " + offenders,
                offenders.isEmpty());
    }

    @Test
    public void jodaIsATestDependencyOnly() throws IOException {
        for (final String build : new String[] { "dependencies.gradle", "dev-dependencies.gradle" }) {
            final String text = new String(Files.readAllBytes(Paths.get(build)), StandardCharsets.UTF_8);
            final int joda = text.indexOf("joda-time");
            assertTrue(build + " has no joda-time test dependency", joda >= 0);
            assertTrue(build + " declares joda-time more than once", text.indexOf("joda-time", text.indexOf("joda-time:2") + 1) < 0);
            final int tests = text.indexOf("testImplementation");
            assertTrue(build + ": joda-time must be declared under testImplementation only", tests >= 0 && tests < joda);
        }
    }
}
