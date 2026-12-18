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

import java.util.Map;

import org.apache.tomcat.jdbc.pool.PoolProperties.InterceptorProperty;
import org.apache.tomcat.jdbc.pool.interceptor.AbstractQueryReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A connection pool interceptor that logs each query slower than its threshold (1 second unless set otherwise, as in
 * {@code SlowQueryLog(threshold=2000)}).
 * <p>
 * It stands in for Tomcat's {@code SlowQueryReport}, which also keeps statistics for up to 1000 distinct queries. Once
 * it has more, each new query sorts those statistics by when they were last used while other threads are still
 * updating them, and the sort can fail the query with "Comparison method violates its general contract!". This one
 * keeps no statistics.
 */
public class SlowQueryLog extends AbstractQueryReport {

    private static final Logger logger = LoggerFactory.getLogger(SlowQueryLog.class);

    /** The class name, as the pool's interceptor setting names it. */
    public static final String INTERCEPTOR = SlowQueryLog.class.getName();

    @Override
    public void setProperties(final Map<String, InterceptorProperty> properties) {
        super.setProperties(properties);
        final InterceptorProperty threshold = properties.get("threshold");
        if (threshold != null) {
            setThreshold(Long.parseLong(threshold.getValue()));
        }
    }

    @Override
    protected String reportSlowQuery(final String query, final Object[] args, final String name, final long start,
            final long delta) {
        final String sql = super.reportSlowQuery(query, args, name, start, delta);
        logger.warn("Slow query ({} ms, over {} ms): {}", delta, this.threshold, sql);
        return sql;
    }

    @Override
    protected void prepareStatement(final String sql, final long time) {
        // nothing kept
    }

    @Override
    protected void prepareCall(final String sql, final long time) {
        // nothing kept
    }

    @Override
    public void closeInvoked() {
        // nothing kept
    }
}
