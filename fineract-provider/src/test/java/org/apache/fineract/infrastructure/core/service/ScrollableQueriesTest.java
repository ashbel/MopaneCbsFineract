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
import static org.junit.Assert.fail;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.apache.fineract.portfolio.tax.service.TaxReadPlatformServiceImpl;
import org.junit.BeforeClass;
import org.junit.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Row mappers that read ahead and step back with {@code ResultSet.previous()} fail on the
 * forward-only result sets {@link JdbcTemplate} creates under MySQL Connector/J 8. H2 rejects
 * {@code previous()} on forward-only result sets in the same way, so these tests use it to show
 * {@link ScrollableQueries} makes such mappers work, including the real tax group mapper.
 */
public class ScrollableQueriesTest {

    private static JdbcTemplate jdbcTemplate;

    @BeforeClass
    public static void createTables() throws Exception {
        final SingleConnectionDataSource dataSource = new SingleConnectionDataSource(
                "jdbc:h2:mem:scrollable;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "", true);
        jdbcTemplate = new JdbcTemplate(dataSource);
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE m_tax_group (id BIGINT PRIMARY KEY, name VARCHAR(50))");
            s.execute("CREATE TABLE m_tax_component (id BIGINT PRIMARY KEY, name VARCHAR(50))");
            s.execute("CREATE TABLE m_tax_group_mappings (id BIGINT PRIMARY KEY, tax_group_id BIGINT,"
                    + " tax_component_id BIGINT, start_date DATE, end_date DATE)");
            s.execute("INSERT INTO m_tax_group VALUES (1, 'VAT'), (2, 'Levy')");
            s.execute("INSERT INTO m_tax_component VALUES (10, 'VAT 15%'), (11, 'Health levy'), (12, 'Stamp duty')");
            s.execute("INSERT INTO m_tax_group_mappings VALUES (100, 1, 10, '2026-01-01', NULL),"
                    + " (101, 1, 11, '2026-01-01', NULL), (102, 2, 12, '2026-01-01', NULL)");
        }
    }

    /** Groups consecutive rows with the same id, stepping back once the id changes. */
    private static final RowMapper<List<Long>> GROUPING_MAPPER = (rs, rowNum) -> {
        final long groupId = rs.getLong("tax_group_id");
        final List<Long> mappingIds = new ArrayList<>();
        mappingIds.add(rs.getLong("id"));
        while (rs.next()) {
            if (rs.getLong("tax_group_id") != groupId) {
                rs.previous();
                break;
            }
            mappingIds.add(rs.getLong("id"));
        }
        return mappingIds;
    };

    private static final String MAPPINGS = "select id, tax_group_id from m_tax_group_mappings";

    @Test
    public void plainJdbcTemplateRejectsPrevious() {
        try {
            jdbcTemplate.query(MAPPINGS + " order by id", GROUPING_MAPPER);
            fail("expected the forward-only result set to reject previous()");
        } catch (final DataAccessException expected) {
            // H2 and Connector/J 8 both refuse previous() on a forward-only result set.
        }
    }

    @Test
    public void groupsRowsOnScrollableResultSet() {
        final List<List<Long>> groups = ScrollableQueries.query(jdbcTemplate, MAPPINGS + " order by id", GROUPING_MAPPER);
        assertEquals(List.of(List.of(100L, 101L), List.of(102L)), groups);
    }

    @Test
    public void queryForObjectBindsArgumentsAndReturnsOneGroup() {
        final List<Long> group = ScrollableQueries.queryForObject(jdbcTemplate,
                MAPPINGS + " where tax_group_id = ? order by id", GROUPING_MAPPER, 1L);
        assertEquals(List.of(100L, 101L), group);
    }

    @Test(expected = EmptyResultDataAccessException.class)
    public void queryForObjectWithoutRowsThrowsLikeJdbcTemplate() {
        ScrollableQueries.queryForObject(jdbcTemplate, MAPPINGS + " where tax_group_id = ?", GROUPING_MAPPER, 99L);
    }

    @Test
    public void taxGroupMapperReadsEveryGroupWithItsComponents() throws Exception {
        final RowMapper<?> mapper = newNested(TaxReadPlatformServiceImpl.class, "TaxGroupMapper");
        final Method schema = mapper.getClass().getDeclaredMethod("getSchema");
        schema.setAccessible(true);
        final String sql = "select " + schema.invoke(mapper) + " order by tg.id, tgm.id";

        final List<?> groups = ScrollableQueries.query(jdbcTemplate, sql, mapper);

        assertEquals(2, groups.size());
        assertEquals(2, ((Collection<?>) field(groups.get(0), "taxAssociations")).size());
        assertEquals(1, ((Collection<?>) field(groups.get(1), "taxAssociations")).size());
    }

    private static RowMapper<?> newNested(final Class<?> outer, final String simpleName) throws Exception {
        for (final Class<?> nested : outer.getDeclaredClasses()) {
            if (nested.getSimpleName().equals(simpleName)) {
                final Constructor<?> constructor = nested.getDeclaredConstructor();
                constructor.setAccessible(true);
                return (RowMapper<?>) constructor.newInstance();
            }
        }
        throw new IllegalArgumentException(simpleName);
    }

    private static Object field(final Object target, final String name) throws Exception {
        final Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }
}
