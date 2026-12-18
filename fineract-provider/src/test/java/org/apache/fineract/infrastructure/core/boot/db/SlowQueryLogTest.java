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
package org.apache.fineract.infrastructure.core.boot.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.fineract.infrastructure.core.service.TomcatJdbcDataSourcePerTenantService;
import org.slf4j.LoggerFactory;
import org.apache.tomcat.jdbc.pool.DataSource;
import org.apache.tomcat.jdbc.pool.PoolProperties;
import org.junit.Test;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * The pools run many distinct queries at once without a query failing in the pool itself, as one could with Tomcat's
 * {@code SlowQueryReport} once it had seen more distinct queries than it keeps statistics for.
 */
public class SlowQueryLogTest {

    private static final int THREADS = 16;
    private static final int QUERIES_PER_THREAD = 3000;

    @Test
    public void runsManyDistinctQueriesAtOnce() throws Exception {
        final DataSource pool = pool(new DataSourceProperties("org.h2.Driver", "jdbc", "h2", 0)
                .getJdbcInterceptors());
        try {
            assertEquals(THREADS * QUERIES_PER_THREAD, runDistinctQueries(pool));
        } finally {
            pool.close(true);
        }
    }

    @Test
    public void logsQueriesSlowerThanTheThreshold() throws Exception {
        final Logger logger = (Logger) LoggerFactory.getLogger(SlowQueryLog.class);
        final ListAppender<ILoggingEvent> logged = new ListAppender<>();
        logged.start();
        logger.addAppender(logged);
        final DataSource pool = pool(SlowQueryLog.INTERCEPTOR + "(threshold=0)");
        try (Connection connection = pool.getConnection(); Statement statement = connection.createStatement()) {
            // takes well over a millisecond
            statement.executeQuery("select count(*) from system_range(1, 2000000) a").close();
        } finally {
            pool.close(true);
            logger.detachAppender(logged);
        }
        assertEquals(1, logged.list.size());
        final String message = logged.list.get(0).getFormattedMessage();
        assertTrue(message, message.startsWith("Slow query (") && message.contains("over 0 ms")
                && message.contains("system_range(1, 2000000)"));
    }

    @Test
    public void leavesFastQueriesUnlogged() throws Exception {
        final Logger logger = (Logger) LoggerFactory.getLogger(SlowQueryLog.class);
        final ListAppender<ILoggingEvent> logged = new ListAppender<>();
        logged.start();
        logger.addAppender(logged);
        final DataSource pool = pool(TomcatJdbcDataSourcePerTenantService.JDBC_INTERCEPTORS);
        try (Connection connection = pool.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeQuery("select 1").close();
        } finally {
            pool.close(true);
            logger.detachAppender(logged);
        }
        assertEquals(0, logged.list.size());
    }

    @Test
    public void poolsUseTheSlowQueryLog() {
        final String interceptors = new DataSourceProperties("org.h2.Driver", "jdbc", "h2", 0).getJdbcInterceptors();
        assertTrue(interceptors, interceptors.contains(SlowQueryLog.INTERCEPTOR));
        assertTrue(interceptors, !interceptors.contains("SlowQueryReport"));
        assertTrue(TomcatJdbcDataSourcePerTenantService.JDBC_INTERCEPTORS, TomcatJdbcDataSourcePerTenantService.JDBC_INTERCEPTORS
                .contains(SlowQueryLog.INTERCEPTOR));
        assertTrue(TomcatJdbcDataSourcePerTenantService.JDBC_INTERCEPTORS,
                !TomcatJdbcDataSourcePerTenantService.JDBC_INTERCEPTORS.contains("SlowQueryReport"));
    }

    private static DataSource pool(final String interceptors) {
        final PoolProperties properties = new PoolProperties();
        properties.setDriverClassName("org.h2.Driver");
        properties.setUrl("jdbc:h2:mem:slowquerylog" + System.nanoTime());
        properties.setUsername("sa");
        properties.setPassword("");
        properties.setMaxActive(THREADS);
        properties.setInitialSize(THREADS);
        properties.setJdbcInterceptors(interceptors);
        return new DataSource(properties);
    }

    /** Each thread runs its own distinct queries, as queries built with literal ids do; returns how many succeeded. */
    private static int runDistinctQueries(final DataSource pool) throws Exception {
        final AtomicInteger done = new AtomicInteger();
        final ExecutorService threads = Executors.newFixedThreadPool(THREADS);
        try {
            final List<Future<?>> results = new ArrayList<>();
            for (int t = 0; t < THREADS; t++) {
                final int thread = t;
                results.add(threads.submit(() -> {
                    for (int q = 0; q < QUERIES_PER_THREAD; q++) {
                        try (Connection connection = pool.getConnection();
                                Statement statement = connection.createStatement();
                                ResultSet rs = statement.executeQuery("select " + (thread * QUERIES_PER_THREAD + q))) {
                            rs.next();
                            done.incrementAndGet();
                        }
                    }
                    return null;
                }));
            }
            for (final Future<?> result : results) {
                result.get();
            }
        } finally {
            threads.shutdown();
            threads.awaitTermination(1, TimeUnit.MINUTES);
        }
        return done.get();
    }
}
