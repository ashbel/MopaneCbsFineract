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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

import java.time.Instant;
import java.util.Optional;

import org.apache.fineract.portfolio.tax.domain.TaxComponentHistory;
import org.apache.fineract.useradministration.domain.AppUser;
import org.eclipse.persistence.descriptors.ClassDescriptor;
import org.eclipse.persistence.descriptors.DescriptorEvent;
import org.eclipse.persistence.descriptors.DescriptorEventManager;
import org.eclipse.persistence.sessions.DatabaseLogin;
import org.eclipse.persistence.sessions.DatabaseSession;
import org.eclipse.persistence.sessions.Project;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.data.domain.AuditorAware;

public class AuditingDescriptorEventListenerTest {

    private static final class Auditable extends AbstractAuditableCustom<Object, Long> {

        private static final long serialVersionUID = 1L;
    }

    private final AppUser currentUser = mock(AppUser.class);
    private AuditorAware<AppUser> previousAuditorAware;

    @Before
    public void useATestAuditor() {
        // the holder is static: keep whatever an earlier Spring test in this JVM put there
        this.previousAuditorAware = AuditingHandlerHolder.auditorAware().orElse(null);
        new AuditingHandlerHolder(() -> Optional.of(this.currentUser));
    }

    @After
    public void restoreTheAuditor() {
        new AuditingHandlerHolder(this.previousAuditorAware);
    }

    @Test
    public void preInsertFillsCreationAuditLostByACascadedMerge() {
        final Auditable entity = new Auditable();

        new AuditingDescriptorEventListener().preInsert(preInsertOf(entity));

        assertNotNull(entity.getCreatedDate());
        assertEquals(entity.getCreatedDate(), entity.getLastModifiedDate());
        assertSame(this.currentUser, entity.getCreatedBy());
        assertSame(this.currentUser, entity.getLastModifiedBy());
    }

    @Test
    public void preInsertKeepsValuesThatAreAlreadySet() {
        final Instant created = Instant.parse("2020-01-02T03:04:05Z");
        final Instant modified = Instant.parse("2021-01-02T03:04:05Z");
        final AppUser creator = mock(AppUser.class);
        final Auditable entity = new Auditable();
        entity.setCreatedDate(created);
        entity.setLastModifiedDate(modified);
        entity.setCreatedBy(creator);
        entity.setLastModifiedBy(creator);

        new AuditingDescriptorEventListener().preInsert(preInsertOf(entity));

        assertEquals(created, entity.getCreatedDate());
        assertEquals(modified, entity.getLastModifiedDate());
        assertSame(creator, entity.getCreatedBy());
        assertSame(creator, entity.getLastModifiedBy());
    }

    @Test
    public void installAddsTheListenerToAuditableDescriptorsOnly() {
        final ClassDescriptor auditable = descriptorFor(TaxComponentHistory.class);
        final ClassDescriptor plain = descriptorFor(String.class);
        final Project project = new Project(new DatabaseLogin());
        project.addDescriptor(auditable);
        project.addDescriptor(plain);
        final DatabaseSession session = project.createDatabaseSession();

        AuditingDescriptorEventListener.install(session);

        assertTrue(hasAuditingListener(auditable.getEventManager()));
        assertFalse(hasAuditingListener(plain.getEventManager()));
    }

    private static DescriptorEvent preInsertOf(final Object entity) {
        final DescriptorEvent event = new DescriptorEvent(entity);
        event.setEventCode(DescriptorEventManager.PreInsertEvent);
        return event;
    }

    private static ClassDescriptor descriptorFor(final Class<?> javaClass) {
        final ClassDescriptor descriptor = new ClassDescriptor();
        descriptor.setJavaClass(javaClass);
        return descriptor;
    }

    private static boolean hasAuditingListener(final DescriptorEventManager eventManager) {
        return eventManager.getEventListeners().stream().anyMatch(AuditingDescriptorEventListener.class::isInstance);
    }
}
