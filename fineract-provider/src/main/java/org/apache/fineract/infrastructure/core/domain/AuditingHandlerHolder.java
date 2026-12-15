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

import java.util.Optional;

import org.apache.fineract.useradministration.domain.AppUser;
import org.springframework.data.domain.AuditorAware;
import org.springframework.stereotype.Component;

/**
 * Bridges the Spring-managed "auditorAware" bean (appContext.xml) to
 * {@link FineractAuditingEntityListener}, which the JPA provider instantiates
 * itself and so cannot receive normal Spring dependency injection.
 */
@Component
public class AuditingHandlerHolder {

    private static volatile AuditorAware<AppUser> auditorAwareBean;

    public AuditingHandlerHolder(final AuditorAware<AppUser> auditorAware) {
        AuditingHandlerHolder.auditorAwareBean = auditorAware;
    }

    static Optional<AuditorAware<AppUser>> auditorAware() {
        return Optional.ofNullable(auditorAwareBean);
    }
}
