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
package org.apache.fineract.infrastructure.core.persistence;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.sql.Connection;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.apache.fineract.infrastructure.core.domain.FlushingIdentityJpaRepository;
import org.apache.fineract.portfolio.paymenttype.domain.PaymentType;
import org.apache.fineract.portfolio.paymenttype.domain.PaymentTypeRepository;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.EclipseLinkJpaVendorAdapter;

/**
 * Saves a new entity through a repository built on {@link FlushingIdentityJpaRepository}
 * with the real EclipseLink metadata, and checks the IDENTITY id is readable straight
 * after {@code save}, as the service layer expects.
 */
public class FlushingIdentityJpaRepositoryTest {

    private static EntityManagerFactory emf;

    @BeforeClass
    public static void openPersistenceUnit() throws Exception {
        final DataSource dataSource = new SimpleDriverDataSource(new org.h2.Driver(),
                "jdbc:h2:mem:flushingidentity;MODE=MySQL;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1", "sa", "");
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE m_payment_type (id BIGINT AUTO_INCREMENT PRIMARY KEY, value VARCHAR(100),"
                    + " description VARCHAR(500), is_cash_payment BOOLEAN, order_position BIGINT)");
        }
        final Map<String, Object> properties = new HashMap<>();
        // Production's platform; it reads the new id with LAST_INSERT_ID(), which H2's
        // MySQL mode provides.
        properties.put("eclipselink.target-database", "MySQL");
        properties.put("eclipselink.ddl-generation", "none");
        properties.put("eclipselink.weaving", "false");
        properties.put("eclipselink.logging.level", "OFF");

        final LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("org.apache.fineract");
        factory.setJpaVendorAdapter(new EclipseLinkJpaVendorAdapter());
        factory.setJpaPropertyMap(properties);
        factory.afterPropertiesSet();
        emf = factory.getObject();
    }

    @AfterClass
    public static void closePersistenceUnit() {
        if (emf != null) {
            emf.close();
        }
    }

    @Test
    public void newEntityHasItsIdRightAfterSave() {
        final EntityManager em = emf.createEntityManager();
        try {
            final JpaRepositoryFactory repositories = new JpaRepositoryFactory(em);
            repositories.setRepositoryBaseClass(FlushingIdentityJpaRepository.class);
            final PaymentTypeRepository repository = repositories.getRepository(PaymentTypeRepository.class);

            em.getTransaction().begin();
            final PaymentType saved = repository.save(PaymentType.create("Cash", "Cash at branch", true, 1L));
            assertNotNull("id must be assigned by save()", saved.getId());

            // Saving it again is an update (merge), which keeps the same id.
            final PaymentType updated = repository.save(saved);
            assertEquals(saved.getId(), updated.getId());
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }
}
