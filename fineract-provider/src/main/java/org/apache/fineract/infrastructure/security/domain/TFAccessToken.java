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
package org.apache.fineract.infrastructure.security.domain;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.UniqueConstraint;

import org.apache.fineract.infrastructure.core.domain.AbstractPersistableCustom;
import org.apache.fineract.infrastructure.core.service.DateUtils;
import org.apache.fineract.infrastructure.security.data.AccessTokenData;
import org.apache.fineract.useradministration.domain.AppUser;

@Entity
@Table(name = "twofactor_access_token",
        uniqueConstraints = {@UniqueConstraint(columnNames = { "token", "appuser_id" }, name = "token_appuser_UNIQUE")})
public class TFAccessToken extends AbstractPersistableCustom<Long> {

    @Column(name = "token", nullable = false, length = 32)
    private String token;

    @ManyToOne
    @JoinColumn(name = "appuser_id", nullable = false)
    private AppUser user;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "valid_from", nullable = false)
    private Date validFrom;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "valid_to", nullable = false)
    private Date validTo;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    public TFAccessToken() {
    }

    public static TFAccessToken create(String token, AppUser user, int tokenLiveTimeInSec) {
        // the tenant's wall-clock time, stored as a server-zone timestamp, as before
        final Instant validFrom = DateUtils.getJavaLocalDateTimeOfTenant().atZone(ZoneId.systemDefault()).toInstant();
        final Instant validTo = validFrom.plusSeconds(tokenLiveTimeInSec);

        return new TFAccessToken(token, user, Date.from(validFrom), Date.from(validTo), true);
    }

    public TFAccessToken(String token, AppUser user, Date validFrom, Date validTo, boolean enabled) {
        this.token = token;
        this.user = user;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.enabled = enabled;
    }

    public boolean isValid() {
        return this.enabled && isDateInTheFuture(getValidToDate())
                && isDateInThePast(getValidFromDate());
    }

    public AccessTokenData toTokenData() {
        return new AccessTokenData(this.token, this.validFrom.toInstant(), this.validTo.toInstant());
    }

    public String getToken() {
        return token;
    }

    public AppUser getUser() {
        return user;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public LocalDateTime getValidFromDate() {
        return DateUtils.toJavaLocalDateTime(validFrom);
    }

    public LocalDateTime getValidToDate() {
        return DateUtils.toJavaLocalDateTime(validTo);
    }

    public void setToken(String token) {
        this.token = token;
    }

    public void setUser(AppUser user) {
        this.user = user;
    }

    public void setValidFrom(Date validFrom) {
        this.validFrom = validFrom;
    }

    public void setValidTo(Date validTo) {
        this.validTo = validTo;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    private boolean isDateInTheFuture(LocalDateTime dateTime) {
        return dateTime.isAfter(DateUtils.getJavaLocalDateTimeOfTenant());
    }

    private boolean isDateInThePast(LocalDateTime dateTime) {
        return dateTime.isBefore(DateUtils.getJavaLocalDateTimeOfTenant());
    }
}
