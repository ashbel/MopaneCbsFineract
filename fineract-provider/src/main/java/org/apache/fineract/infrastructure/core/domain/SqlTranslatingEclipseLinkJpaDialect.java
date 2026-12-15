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

import java.sql.SQLException;

import org.eclipse.persistence.exceptions.EclipseLinkException;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.support.SQLExceptionSubclassTranslator;
import org.springframework.jdbc.support.SQLExceptionTranslator;
import org.springframework.orm.jpa.vendor.EclipseLinkJpaDialect;

/**
 * Translates EclipseLink database errors by their SQL cause, as Spring already does for JDBC.
 * <p>
 * Spring's {@link EclipseLinkJpaDialect} turns every EclipseLink {@code DatabaseException} into a generic
 * {@code JpaSystemException}. Services catch {@code DataIntegrityViolationException} to turn duplicate keys into
 * 403 domain errors, so a duplicate fund, code or account number format answered 500 instead. Since
 * {@link FlushingIdentityJpaRepository} flushes on {@code save()}, these errors are raised inside those try blocks.
 */
public class SqlTranslatingEclipseLinkJpaDialect extends EclipseLinkJpaDialect {

    private static final long serialVersionUID = 1L;

    private final transient SQLExceptionTranslator sqlExceptionTranslator = new SQLExceptionSubclassTranslator();

    @Override
    public DataAccessException translateExceptionIfPossible(final RuntimeException ex) {
        final SQLException sqlException = findSqlException(ex);
        if (sqlException != null) {
            final DataAccessException translated = this.sqlExceptionTranslator.translate("JPA", null, sqlException);
            if (translated != null) { return translated; }
        }
        return super.translateExceptionIfPossible(ex);
    }

    static SQLException findSqlException(final Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; current != null && depth < 16; depth++) {
            if (current instanceof SQLException) { return (SQLException) current; }
            Throwable next = current.getCause();
            if (next == null && current instanceof EclipseLinkException) {
                next = ((EclipseLinkException) current).getInternalException();
            }
            current = next == current ? null : next;
        }
        return null;
    }
}
