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

import org.eclipse.persistence.descriptors.ClassDescriptor;
import org.eclipse.persistence.descriptors.DescriptorEvent;
import org.eclipse.persistence.descriptors.DescriptorEventAdapter;
import org.eclipse.persistence.sessions.Session;

/**
 * Fills in creation audit fields just before EclipseLink builds the INSERT row
 * of an {@link AbstractAuditableCustom} entity.
 * <p>
 * {@link FineractAuditingEntityListener} sets them in @PrePersist, which is
 * enough for an entity passed to {@code persist}. It is not enough for a new
 * entity that EclipseLink reaches by cascading a merge, for example a
 * {@code TaxComponentHistory} added to an already managed {@code TaxComponent}
 * before {@code repository.save(taxComponent)}. EclipseLink 4 runs @PrePersist
 * on the child while it cascades that merge, and @PrePersist sets every audit
 * field. By the time the row is built, {@code createdBy} and
 * {@code lastModifiedBy} on that same instance are null again while the dates
 * survive, most likely because the merge does not carry over references to the
 * security context's AppUser, which was loaded outside this unit of work.
 * The row is then inserted with a NULL {@code createdby_id}: a 500 where the
 * column is NOT NULL ({@code m_tax_component_history},
 * {@code m_tax_group_mappings}) and a silently missing creator elsewhere, for
 * example {@code m_staff_assignment_history} and
 * {@code m_mandatory_savings_schedule}.
 * <p>
 * The pre-insert event runs after every merge, just before the row is built
 * from the entity, so values set here are written. Only empty fields are
 * filled, so values set by @PrePersist or by application code are kept.
 */
public class AuditingDescriptorEventListener extends DescriptorEventAdapter {

    private final FineractAuditingEntityListener auditing = new FineractAuditingEntityListener();

    /**
     * Adds this listener to the descriptor of every {@link AbstractAuditableCustom}
     * entity in the session.
     */
    public static void install(final Session session) {
        final AuditingDescriptorEventListener listener = new AuditingDescriptorEventListener();
        for (final ClassDescriptor descriptor : session.getDescriptors().values()) {
            if (descriptor.getJavaClass() != null && AbstractAuditableCustom.class.isAssignableFrom(descriptor.getJavaClass())) {
                descriptor.getEventManager().addListener(listener);
            }
        }
    }

    @Override
    public void preInsert(final DescriptorEvent event) {
        this.auditing.fillMissingCreateAudit(event.getSource());
    }
}
