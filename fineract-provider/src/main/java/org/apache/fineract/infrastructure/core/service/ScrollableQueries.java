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

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;

import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.ArgumentPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.RowMapperResultSetExtractor;

/**
 * Runs queries on scrollable ({@code TYPE_SCROLL_INSENSITIVE}) result sets for the row mappers
 * and extractors that read ahead into the next group of rows and step back with
 * {@link ResultSet#previous()}.
 * <p>
 * {@link JdbcTemplate} creates forward-only result sets. MySQL Connector/J 5.1, which this
 * fork used before the Java 21 upgrade, still allowed {@code previous()} on them; Connector/J 8
 * rejects it with "Operation not allowed for a result set of type ResultSet.TYPE_FORWARD_ONLY".
 * Connector/J reads the whole result into memory either way, so a scrollable result set costs
 * nothing extra.
 */
public final class ScrollableQueries {

    private ScrollableQueries() {}

    public static <T> T query(final JdbcTemplate jdbcTemplate, final String sql, final ResultSetExtractor<T> extractor,
            final Object... args) {
        return jdbcTemplate.query(scrollable(sql, args), extractor);
    }

    public static <T> List<T> query(final JdbcTemplate jdbcTemplate, final String sql, final RowMapper<T> rowMapper,
            final Object... args) {
        return query(jdbcTemplate, sql, new RowMapperResultSetExtractor<>(rowMapper), args);
    }

    /** Like {@link JdbcTemplate#queryForObject(String, RowMapper, Object...)}: exactly one result or an exception. */
    public static <T> T queryForObject(final JdbcTemplate jdbcTemplate, final String sql, final RowMapper<T> rowMapper,
            final Object... args) {
        return DataAccessUtils.requiredSingleResult(query(jdbcTemplate, sql, rowMapper, args));
    }

    static PreparedStatementCreator scrollable(final String sql, final Object... args) {
        return connection -> {
            final PreparedStatement statement = connection.prepareStatement(sql, ResultSet.TYPE_SCROLL_INSENSITIVE,
                    ResultSet.CONCUR_READ_ONLY);
            new ArgumentPreparedStatementSetter(args).setValues(statement);
            return statement;
        };
    }
}
