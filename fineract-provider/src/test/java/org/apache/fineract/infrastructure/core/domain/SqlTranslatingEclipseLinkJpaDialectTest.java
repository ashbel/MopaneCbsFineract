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
package org.apache.fineract.infrastructure.core.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.SQLTransactionRollbackException;

import jakarta.persistence.PersistenceException;

import org.eclipse.persistence.exceptions.DatabaseException;
import org.junit.Test;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.jpa.JpaSystemException;

/**
 * A duplicate key must reach services as {@link DataIntegrityViolationException}, which is what their catch blocks
 * turn into 403 domain errors. Spring's EclipseLink dialect alone gives {@link JpaSystemException}, which became 500.
 */
public class SqlTranslatingEclipseLinkJpaDialectTest {

    private final SqlTranslatingEclipseLinkJpaDialect dialect = new SqlTranslatingEclipseLinkJpaDialect();

    @Test
    public void duplicateKeyIsDataIntegrityViolation() {
        SQLIntegrityConstraintViolationException duplicate = new SQLIntegrityConstraintViolationException(
                "Duplicate entry 'fund-1' for key 'fund_externalid_org'", "23000", 1062);

        DataAccessException translated = translate(duplicate);

        assertTrue(translated.getClass().getName(), translated instanceof DataIntegrityViolationException);
        // Services match the constraint name in the most specific cause.
        assertEquals(duplicate, translated.getMostSpecificCause());
    }

    @Test
    public void deadlockIsConcurrencyFailure() {
        DataAccessException translated = translate(new SQLTransactionRollbackException("Deadlock found when trying to get lock",
                "40001", 1213));

        assertTrue(translated.getClass().getName(), translated instanceof ConcurrencyFailureException);
    }

    @Test
    public void errorWithoutSqlCauseKeepsSpringTranslation() {
        DataAccessException translated = this.dialect.translateExceptionIfPossible(new PersistenceException("no SQL cause"));

        assertTrue(translated.getClass().getName(), translated instanceof JpaSystemException);
    }

    private DataAccessException translate(final java.sql.SQLException sqlException) {
        // EclipseLink wraps the driver error in a DatabaseException, and its EntityManager wraps that in a
        // PersistenceException.
        return this.dialect.translateExceptionIfPossible(new PersistenceException(DatabaseException.sqlException(sqlException)));
    }
}
