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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Updates the stored Flyway checksum of an already-applied migration whose file had to be corrected, so that Flyway's
 * validation on startup still passes.
 *
 * <p>
 * Each correction names the exact checksum the uncorrected file produced. A row is only rewritten when it still holds
 * that checksum, so any other drift is left for Flyway to report, and running this again changes nothing.
 */
public final class FlywayChecksumRealignment {

    private static final Logger LOG = LoggerFactory.getLogger(FlywayChecksumRealignment.class);

    /** A migration file that was corrected after it had been applied to existing tenants. */
    record Correction(String version, int previousChecksum, int correctedChecksum, String reason) {}

    static final List<Correction> CORE_DB_CORRECTIONS = List.of(
            // MySQL only treats "--" as a comment when whitespace follows. Line 25 read "--Journal entries ...", which
            // older Flyway stripped but Flyway 10 sends to MySQL, so a fresh tenant database failed at V271.
            new Correction("271", -24702272, -389334217, "comment without a space after --"));

    private FlywayChecksumRealignment() {}

    public static int realignCoreDb(final DataSource dataSource) {
        return realign(dataSource, CORE_DB_CORRECTIONS);
    }

    static int realign(final DataSource dataSource, final List<Correction> corrections) {
        try (Connection connection = dataSource.getConnection()) {
            if (!historyTableExists(connection)) { return 0; }
            int updated = 0;
            try (PreparedStatement update = connection
                    .prepareStatement("UPDATE flyway_schema_history SET checksum = ? WHERE version = ? AND checksum = ?")) {
                for (final Correction correction : corrections) {
                    update.setInt(1, correction.correctedChecksum());
                    update.setString(2, correction.version());
                    update.setInt(3, correction.previousChecksum());
                    final int rows = update.executeUpdate();
                    if (rows > 0) {
                        LOG.info("Realigned Flyway checksum of V{} ({})", correction.version(), correction.reason());
                    }
                    updated += rows;
                }
            }
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
            return updated;
        } catch (final SQLException e) {
            throw new IllegalStateException("Could not realign Flyway checksums", e);
        }
    }

    private static boolean historyTableExists(final Connection connection) throws SQLException {
        for (final String name : new String[] { "flyway_schema_history", "FLYWAY_SCHEMA_HISTORY" }) {
            try (ResultSet tables = connection.getMetaData().getTables(connection.getCatalog(), null, name, new String[] { "TABLE" })) {
                if (tables.next()) { return true; }
            }
        }
        return false;
    }
}
