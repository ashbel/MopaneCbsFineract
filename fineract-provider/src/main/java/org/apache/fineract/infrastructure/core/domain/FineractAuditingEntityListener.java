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

import java.time.Instant;
import java.util.Optional;

import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;

import org.apache.fineract.useradministration.domain.AppUser;

/**
 * Registered as the JPA default entity listener (see orm.xml) in place of Spring
 * Data's own AuditingEntityListener. That listener is @Configurable and needs
 * AspectJ load-time weaving to reach the Spring-managed AuditingHandler; this
 * app never configured a load-time weaver, so on Spring Boot 3 / Spring 6 it
 * silently no-ops instead of throwing, leaving created_date / lastmodified_date
 * null (a NOT NULL violation wherever the column enforces it, e.g.
 * acc_gl_journal_entry). This listener reaches the same AuditorAware bean
 * through a plain static holder instead of relying on that weaving.
 * <p>
 * {@link AuditingDescriptorEventListener} calls {@link #fillMissingCreateAudit}
 * just before each INSERT, for new entities whose creator EclipseLink dropped
 * during a cascaded merge.
 */
public class FineractAuditingEntityListener {

    @PrePersist
    public void touchForCreate(final Object target) {
        final AbstractAuditableCustom<AppUser, ?> auditable = asAuditable(target);
        if (auditable == null) {
            return;
        }
        final Instant now = Instant.now();
        auditable.setCreatedDate(now);
        auditable.setLastModifiedDate(now);
        currentAuditor().ifPresent(auditable::setCreatedBy);
        currentAuditor().ifPresent(auditable::setLastModifiedBy);
    }

    /**
     * Sets whichever creation and modification fields are still empty, keeping
     * any that are already set. Used at INSERT time, see
     * {@link AuditingDescriptorEventListener}.
     */
    public void fillMissingCreateAudit(final Object target) {
        final AbstractAuditableCustom<AppUser, ?> auditable = asAuditable(target);
        if (auditable == null) {
            return;
        }
        final Instant now = Instant.now();
        if (auditable.getCreatedDate() == null) {
            auditable.setCreatedDate(now);
        }
        if (auditable.getLastModifiedDate() == null) {
            auditable.setLastModifiedDate(now);
        }
        if (auditable.getCreatedBy() == null) {
            currentAuditor().ifPresent(auditable::setCreatedBy);
        }
        if (auditable.getLastModifiedBy() == null) {
            currentAuditor().ifPresent(auditable::setLastModifiedBy);
        }
    }

    @PreUpdate
    public void touchForUpdate(final Object target) {
        final AbstractAuditableCustom<AppUser, ?> auditable = asAuditable(target);
        if (auditable == null) {
            return;
        }
        auditable.setLastModifiedDate(Instant.now());
        currentAuditor().ifPresent(auditable::setLastModifiedBy);
    }

    @SuppressWarnings("unchecked")
    private AbstractAuditableCustom<AppUser, ?> asAuditable(final Object target) {
        return target instanceof AbstractAuditableCustom ? (AbstractAuditableCustom<AppUser, ?>) target : null;
    }

    private Optional<AppUser> currentAuditor() {
        return AuditingHandlerHolder.auditorAware().flatMap(org.springframework.data.domain.AuditorAware::getCurrentAuditor);
    }
}
