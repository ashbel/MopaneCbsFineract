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

import java.io.Serializable;

import jakarta.persistence.EntityManager;

import org.springframework.data.jpa.repository.support.JpaEntityInformation;
import org.springframework.data.jpa.repository.support.SimpleJpaRepository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Base class for every Spring Data repository in the platform (wired through the
 * {@code base-class} attribute of each {@code <jpa:repositories>} element).
 * <p>
 * Entities use {@code GenerationType.IDENTITY}, so their id comes from the database
 * on INSERT. OpenJPA, the provider this fork ran on until the Java 21 upgrade, filled
 * the id in when an entity was saved. EclipseLink only does so when the unit of work
 * is flushed, so code written as {@code repository.save(entity); entity.getId()} read
 * {@code null} and failed later: office hierarchies, loan calendar instances, and the
 * {@code resourceId} returned by many create commands.
 * <p>
 * {@link #save} therefore flushes after persisting a new entity whose id is still
 * unset, which restores the behaviour the service layer was written against without
 * touching each of the call sites. Updates (merge) are unchanged.
 */
public class FlushingIdentityJpaRepository<T, ID extends Serializable> extends SimpleJpaRepository<T, ID> {

    private final JpaEntityInformation<T, ?> entityInformation;
    private final EntityManager entityManager;

    public FlushingIdentityJpaRepository(final JpaEntityInformation<T, ?> entityInformation, final EntityManager entityManager) {
        super(entityInformation, entityManager);
        this.entityInformation = entityInformation;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public <S extends T> S save(final S entity) {
        if (!this.entityInformation.isNew(entity)) {
            return super.save(entity);
        }
        this.entityManager.persist(entity);
        if (this.entityInformation.getId(entity) == null) {
            this.entityManager.flush();
        }
        return entity;
    }
}
