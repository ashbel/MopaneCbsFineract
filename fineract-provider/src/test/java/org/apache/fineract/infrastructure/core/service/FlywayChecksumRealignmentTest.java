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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.ValidateResult;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.Before;
import org.junit.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Proves that a tenant which applied the uncorrected V271 still passes Flyway validation once its checksum is
 * realigned, using Flyway's own checksum of the real migration file.
 */
public class FlywayChecksumRealignmentTest {

    private static final int UNCORRECTED_V271 = -24702272;

    private JdbcDataSource dataSource;
    private JdbcTemplate jdbc;

    @Before
    public void setUp() {
        this.dataSource = new JdbcDataSource();
        this.dataSource.setURL("jdbc:h2:mem:checksum" + System.nanoTime()
                + ";DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE");
        this.dataSource.setUser("sa");
        this.jdbc = new JdbcTemplate(this.dataSource);
    }

    @Test
    public void realignedV271PassesFlywayValidationAgainstTheCorrectedFile() {
        createHistoryWithV271(UNCORRECTED_V271);
        assertFalse("the uncorrected checksum must fail validation, or this test proves nothing", validate().validationSuccessful);

        assertEquals(1, FlywayChecksumRealignment.realignCoreDb(this.dataSource));

        final ValidateResult result = validate();
        assertTrue(String.valueOf(result.invalidMigrations), result.validationSuccessful);
    }

    @Test
    public void runningAgainChangesNothing() {
        createHistoryWithV271(UNCORRECTED_V271);
        assertEquals(1, FlywayChecksumRealignment.realignCoreDb(this.dataSource));
        assertEquals(0, FlywayChecksumRealignment.realignCoreDb(this.dataSource));
    }

    @Test
    public void unexpectedChecksumIsLeftForFlywayToReport() {
        createHistoryWithV271(12345);
        assertEquals(0, FlywayChecksumRealignment.realignCoreDb(this.dataSource));
        assertEquals(Integer.valueOf(12345),
                this.jdbc.queryForObject("SELECT checksum FROM flyway_schema_history WHERE version = '271'", Integer.class));
    }

    @Test
    public void databaseWithoutHistoryIsLeftAlone() {
        assertEquals(0, FlywayChecksumRealignment.realign(this.dataSource, FlywayChecksumRealignment.CORE_DB_CORRECTIONS));
        assertEquals(0, FlywayChecksumRealignment.realign(this.dataSource, List.of()));
    }

    private void createHistoryWithV271(final int checksum) {
        this.jdbc.execute("CREATE TABLE flyway_schema_history (installed_rank INT NOT NULL, version VARCHAR(50), "
                + "description VARCHAR(200) NOT NULL, type VARCHAR(20) NOT NULL, script VARCHAR(1000) NOT NULL, checksum INT, "
                + "installed_by VARCHAR(100) NOT NULL, installed_on TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                + "execution_time INT NOT NULL, success BOOLEAN NOT NULL, PRIMARY KEY (installed_rank))");
        this.jdbc.update("INSERT INTO flyway_schema_history (installed_rank, version, description, type, script, checksum, "
                + "installed_by, execution_time, success) VALUES (1, '271', 'accounting for client charges', 'SQL', "
                + "'V271__accounting_for_client_charges.sql', ?, 'test', 1, TRUE)", checksum);
    }

    private ValidateResult validate() {
        // Only V271 is applied here, so every other migration is pending and must not count as a failure.
        return Flyway.configure().dataSource(this.dataSource).locations("classpath:sql/migrations/core_db").outOfOrder(true)
                .placeholderPrefix("X{").ignoreMigrationPatterns("*:pending").load().validateWithResult();
    }
}
