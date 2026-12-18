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
package org.apache.fineract.mopane.whatsapp.domain;

import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

import org.apache.fineract.infrastructure.core.domain.AbstractPersistableCustom;
import org.apache.fineract.infrastructure.core.service.DateUtils;
import org.apache.fineract.organisation.staff.domain.Staff;
import org.apache.fineract.portfolio.client.domain.Client;
import org.apache.fineract.useradministration.domain.AppUser;

@Entity
@Table(name = "m_whatsapp_messages_outbound")
public class WhatsAppOutboundMessage extends AbstractPersistableCustom<Long> {

    @ManyToOne(optional = false)
    @JoinColumn(name = "notification_type_id", nullable = false)
    private WhatsAppNotificationType notificationType;

    @Column(name = "audience", nullable = false, length = 20)
    private String audience;

    @ManyToOne(optional = true)
    @JoinColumn(name = "client_id")
    private Client client;

    @ManyToOne(optional = true)
    @JoinColumn(name = "staff_id")
    private Staff staff;

    @ManyToOne(optional = true)
    @JoinColumn(name = "appuser_id")
    private AppUser appUser;

    @Column(name = "mobile_no", nullable = false, length = 50)
    private String mobileNo;

    @Column(name = "template_name", nullable = false, length = 200)
    private String templateName;

    @Column(name = "template_language", nullable = false, length = 10)
    private String templateLanguage;

    @Column(name = "payload_json")
    private String payloadJson;

    @Column(name = "status_enum", nullable = false)
    private Integer statusEnum;

    @Column(name = "wamid", length = 255)
    private String wamid;

    @Column(name = "error_code", length = 50)
    private String errorCode;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "submittedon_date", nullable = false)
    @Temporal(TemporalType.TIMESTAMP)
    private Date submittedOnDate;

    @Column(name = "sent_on_date")
    @Temporal(TemporalType.TIMESTAMP)
    private Date sentOnDate;

    @Column(name = "delivered_on_date")
    @Temporal(TemporalType.TIMESTAMP)
    private Date deliveredOnDate;

    protected WhatsAppOutboundMessage() {}

    public static WhatsAppOutboundMessage pendingClient(final WhatsAppNotificationType notificationType, final Client client,
            final String mobileNo, final String payloadJson) {
        return new WhatsAppOutboundMessage(notificationType, notificationType.getAudience(), client, null, null, mobileNo,
                notificationType.getTemplateName(), notificationType.getTemplateLanguage(), payloadJson);
    }

    public static WhatsAppOutboundMessage pendingStaff(final WhatsAppNotificationType notificationType, final Staff staff,
            final AppUser appUser, final String mobileNo, final String payloadJson) {
        return new WhatsAppOutboundMessage(notificationType, notificationType.getAudience(), null, staff, appUser, mobileNo,
                notificationType.getTemplateName(), notificationType.getTemplateLanguage(), payloadJson);
    }

    private WhatsAppOutboundMessage(final WhatsAppNotificationType notificationType, final String audience, final Client client,
            final Staff staff, final AppUser appUser, final String mobileNo, final String templateName, final String templateLanguage,
            final String payloadJson) {
        this.notificationType = notificationType;
        this.audience = audience;
        this.client = client;
        this.staff = staff;
        this.appUser = appUser;
        this.mobileNo = mobileNo;
        this.templateName = templateName;
        this.templateLanguage = templateLanguage;
        this.payloadJson = payloadJson;
        this.statusEnum = WhatsAppMessageStatusType.PENDING.getValue();
        this.submittedOnDate = DateUtils.toDate(DateUtils.getJavaLocalDateTimeOfTenant());
    }

    public void markSent(final String wamid) {
        this.wamid = wamid;
        this.statusEnum = WhatsAppMessageStatusType.SENT.getValue();
        this.sentOnDate = DateUtils.toDate(DateUtils.getJavaLocalDateTimeOfTenant());
        this.errorCode = null;
        this.errorMessage = null;
    }

    public void markFailed(final String errorCode, final String errorMessage) {
        this.statusEnum = WhatsAppMessageStatusType.FAILED.getValue();
        this.errorCode = errorCode;
        if (errorMessage != null && errorMessage.length() > 500) {
            this.errorMessage = errorMessage.substring(0, 500);
        } else {
            this.errorMessage = errorMessage;
        }
    }

    public void applyWebhookStatus(final WhatsAppMessageStatusType status, final String errorCode, final String errorMessage) {
        if (status == null || status == WhatsAppMessageStatusType.INVALID) {
            return;
        }
        if (this.statusEnum != null && status.getValue() < this.statusEnum.intValue()
                && status != WhatsAppMessageStatusType.FAILED) {
            return;
        }
        this.statusEnum = status.getValue();
        if (status == WhatsAppMessageStatusType.DELIVERED || status == WhatsAppMessageStatusType.READ) {
            this.deliveredOnDate = DateUtils.toDate(DateUtils.getJavaLocalDateTimeOfTenant());
        }
        if (status == WhatsAppMessageStatusType.FAILED) {
            markFailed(errorCode, errorMessage);
        }
    }

    public WhatsAppNotificationType getNotificationType() {
        return this.notificationType;
    }

    public Client getClient() {
        return this.client;
    }

    public Staff getStaff() {
        return this.staff;
    }

    public String getMobileNo() {
        return this.mobileNo;
    }

    public String getTemplateName() {
        return this.templateName;
    }

    public String getTemplateLanguage() {
        return this.templateLanguage;
    }

    public String getPayloadJson() {
        return this.payloadJson;
    }

    public Integer getStatusEnum() {
        return this.statusEnum;
    }

    public String getWamid() {
        return this.wamid;
    }

    public String getErrorCode() {
        return this.errorCode;
    }
}
