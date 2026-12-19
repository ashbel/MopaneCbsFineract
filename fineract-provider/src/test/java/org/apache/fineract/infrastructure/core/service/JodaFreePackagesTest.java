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
 * Joda-Time is being replaced with java.time one package at a time (assessment section 14.3). Once a package has moved,
 * it must not use Joda again. Add a package (or a single file, for a package that is only partly moved) here when it moves;
 * list files of a moved package that must wait for another module in {@link #NOT_YET}.
 */
public class JodaFreePackagesTest {

    private static final List<String> MIGRATED = Arrays.asList("organisation/staff", "organisation/office", "infrastructure/hooks",
            "infrastructure/survey", "spm", "adhocquery", "organisation/teller", "infrastructure/dataqueries",
            "accounting/provisioning", "infrastructure/campaigns", "infrastructure/reportmailingjob",
            "organisation/provisioning", "infrastructure/core/domain/AbstractAuditableCustom.java",
            "infrastructure/core/domain/FineractAuditingEntityListener.java", "portfolio/shareproducts", "portfolio/shareaccounts",
            "commands", "portfolio/note", "infrastructure/security", "notification", "accounting/closure", "accounting/accrual",
            "portfolio/tax", "portfolio/floatingrates", "portfolio/search", "accounting/journalentry",
            "portfolio/charge", "portfolio/meeting", "infrastructure/gcm", "infrastructure/entityaccess",
            "infrastructure/creditbureau", "infrastructure/configuration", "portfolio/address", "portfolio/common",
            "portfolio/self/registration", "mopane/mobiledevice", "mopane/whatsapp", "portfolio/group",
            "portfolio/client", "portfolio/collectionsheet",
            "portfolio/loanproduct", "portfolio/accountdetails", "scheduledjobs", "portfolio/account", "portfolio/self",
            "infrastructure/bulkimport", "portfolio/interestratechart",
            "organisation/holiday", "organisation/workingdays", "portfolio/calendar", "portfolio/savings",
            "infrastructure/core/domain/LocalDateInterval.java", "portfolio/loanaccount/data", "portfolio/loanaccount/guarantor/data",
            "portfolio/loanaccount/rescheduleloan/data/LoanRescheduleRequestData.java",
            "portfolio/loanaccount/rescheduleloan/data/LoanRescheduleRequestTimelineData.java",
            "portfolio/loanaccount/service/LoanReadPlatformService.java", "portfolio/loanaccount/service/LoanReadPlatformServiceImpl.java",
            "portfolio/loanaccount/service/LoanChargeReadPlatformServiceImpl.java",
            "portfolio/loanaccount/guarantor/service/GuarantorReadPlatformServiceImpl.java",
            "portfolio/loanaccount/rescheduleloan/service/LoanRescheduleRequestReadPlatformServiceImpl.java");

    /**
     * Files inside a migrated package that stay on Joda until the module they serve moves. Each must still exist; take it
     * off this list when it moves.
     */
    private static final List<String> NOT_YET = Arrays.asList(
            // what loans and savings hand to a transfer, and the service that passes it back to them (Joda dates and formatter)
            "portfolio/account/data/AccountTransferDTO.java", "portfolio/account/service/AccountTransfersWritePlatformServiceImpl.java",
            // writes the Joda dates of the loan, savings and calendar data that imports send
            "infrastructure/bulkimport/importhandler/helper/DateSerializer.java",
            // what the loan schedule generator and accruals work with (Joda dates)
            "portfolio/loanaccount/data/DisbursementData.java", "portfolio/loanaccount/data/LoanScheduleAccrualData.java",
            "portfolio/loanaccount/data/LoanTermVariationsData.java", "portfolio/loanaccount/data/LoanTermVariationsDataWrapper.java",
            "portfolio/loanaccount/data/ScheduleGeneratorDTO.java");

    /**
     * Calls that hand back a Joda value without the caller importing Joda, {@code DateUtils.toJodaLocalDate} included. A
     * migrated package may still make one where it passes the value straight to a module that is still on Joda: such a
     * line converts it, by passing the call straight into a {@code toJava...} conversion, or says so with a
     * {@code // Joda boundary:} comment naming that module, so the remaining boundaries can be found with grep.
     */
    private static final Pattern JODA_RETURNING_CALL = Pattern.compile("\\b(getLocalDateOfTenant|getLocalDateTimeOfTenant"
            + "|getDateTimeZoneOfTenant|DateUtils\\.toJodaLocalDate|JdbcSupport\\.getDateTime|JdbcSupport\\.getLocalDate|JdbcSupport\\.getLocalTime"
            + "|extractMonthDayNamed|extractLocalDateNamed|extractLocalTimeNamed|extractLocalDateAsArrayNamed"
            + "|isChangeInLocalTimeParameterNamed|isChangeInLocalDateParameterNamed|localDateValueOfParameterNamed"
            + "|localTimeValueOfParameterNamed|DateUtils\\.parseLocalDate)\\(");

    /** The Joda-returning call passed straight into a conversion: {@code toJavaLocalDate(helper.extractLocalDateNamed(...))}. */
    private static final Pattern CONVERTED_CALL = Pattern.compile("toJava\\w*\\([^(),;]*" + JODA_RETURNING_CALL.pattern());

    @Test
    public void migratedPackagesDoNotUseJoda() throws IOException {
        final Path root = Paths.get("src/main/java/org/apache/fineract");
        assertTrue("run from the fineract-provider directory", Files.isDirectory(root));

        final List<String> offenders = new ArrayList<>();
        for (final String file : NOT_YET) {
            assertTrue("no such file: " + file, Files.isRegularFile(root.resolve(file)));
        }
        for (final String pkg : MIGRATED) {
            final Path dir = root.resolve(pkg);
            assertTrue("no such package or file: " + pkg, Files.exists(dir));
            try (Stream<Path> files = Files.walk(dir)) {
                files.filter(p -> p.toString().endsWith(".java"))
                        .filter(p -> !NOT_YET.contains(root.relativize(p).toString().replace('\\', '/'))).forEach(p -> {
                    try {
                        final String source = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                        if (source.contains("org.joda.time")) {
                            offenders.add(root.relativize(p).toString());
                        }
                        final String[] lines = source.split("\\R", -1);
                        for (int i = 0; i < lines.length; i++) {
                            if (JODA_RETURNING_CALL.matcher(lines[i]).find() && !CONVERTED_CALL.matcher(lines[i]).find()
                                    && !lines[i].contains("// Joda boundary:")) {
                                offenders.add(root.relativize(p) + ":" + (i + 1) + " " + lines[i].trim());
                            }
                        }
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                });
            }
        }
        assertTrue("These files in migrated packages use Joda-Time again, directly or through a call that returns a Joda "
                + "value: " + offenders, offenders.isEmpty());
    }

    @Test
    public void recognisesCallsThatReturnJodaValues() {
        for (final String joda : new String[] { "DateUtils.getLocalDateOfTenant().toDate()", "DateUtils.getLocalDateTimeOfTenant()",
                "JdbcSupport.getLocalDate(rs, \"d\")", "command.localDateValueOfParameterNamed(\"d\")",
                "helper.extractLocalDateNamed(\"d\", e)", "command.isChangeInLocalDateParameterNamed(\"d\", v)",
                "helper.extractMonthDayNamed(\"d\", e)", "DateUtils.toJodaLocalDate(date)" }) {
            assertTrue(joda, JODA_RETURNING_CALL.matcher(joda).find());
        }
        for (final String java : new String[] { "DateUtils.getJavaLocalDateOfTenant()", "DateUtils.getJavaLocalDateTimeOfTenant()",
                "JdbcSupport.getJavaLocalDate(rs, \"d\")", "command.javaLocalDateValueOfParameterNamed(\"d\")",
                "helper.extractJavaLocalDateNamed(\"d\", e)", "command.isChangeInJavaLocalDateParameterNamed(\"d\", v)",
                "helper.extractJavaMonthDayNamed(\"d\", e)" }) {
            assertTrue(java, !JODA_RETURNING_CALL.matcher(java).find());
        }
        assertTrue(CONVERTED_CALL.matcher("DateUtils.toJavaLocalDate(helper.extractLocalDateNamed(\"d\", e))").find());
        assertTrue(CONVERTED_CALL.matcher("DateUtils.toJavaLocalDate(DateUtils.getLocalDateOfTenant())").find());
        // a conversion elsewhere on the line does not cover the call
        assertTrue(!CONVERTED_CALL.matcher("foo(DateUtils.toJavaLocalDate(x), DateUtils.getLocalDateOfTenant())").find());
        assertTrue(!CONVERTED_CALL.matcher("DateUtils.toJavaLocalDate(x).isAfter(DateUtils.getLocalDateOfTenant())").find());
    }
}
