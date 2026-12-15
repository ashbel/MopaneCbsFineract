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
package org.apache.fineract.mopane.whatsapp.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.apache.fineract.organisation.staff.domain.Staff;
import org.apache.fineract.useradministration.domain.AppUser;
import org.apache.fineract.useradministration.domain.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class WhatsAppStaffNotificationService {

    private static final Logger logger = LoggerFactory.getLogger(WhatsAppStaffNotificationService.class);

    private static final Map<String, String> TYPE_BY_OBJECT_ACTION = new HashMap<>();

    static {
        TYPE_BY_OBJECT_ACTION.put("client:created", "STAFF_CLIENT_CREATED");
        TYPE_BY_OBJECT_ACTION.put("center:created", "STAFF_CENTER_CREATED");
        TYPE_BY_OBJECT_ACTION.put("group:created", "STAFF_GROUP_CREATED");
        TYPE_BY_OBJECT_ACTION.put("savingsAccount:depositMade", "STAFF_SAVINGS_DEPOSIT");
        TYPE_BY_OBJECT_ACTION.put("shareProduct:dividendPosted", "STAFF_SHARE_DIVIDEND");
        TYPE_BY_OBJECT_ACTION.put("fixedDeposit:created", "STAFF_FIXED_DEPOSIT_CREATED");
        TYPE_BY_OBJECT_ACTION.put("recurringDepositAccount:created", "STAFF_RECURRING_DEPOSIT_CREATED");
        TYPE_BY_OBJECT_ACTION.put("fixedDeposit:approved", "STAFF_FIXED_DEPOSIT_APPROVED");
        TYPE_BY_OBJECT_ACTION.put("recurringDepositAccount:approved", "STAFF_RECURRING_DEPOSIT_APPROVED");
        TYPE_BY_OBJECT_ACTION.put("savingsAccount:approved", "STAFF_SAVINGS_APPROVED");
        TYPE_BY_OBJECT_ACTION.put("savingsAccount:interestPosted", "STAFF_SAVINGS_INTEREST");
        TYPE_BY_OBJECT_ACTION.put("loan:created", "STAFF_LOAN_CREATED");
        TYPE_BY_OBJECT_ACTION.put("loan:approved", "STAFF_LOAN_APPROVED");
        TYPE_BY_OBJECT_ACTION.put("loan:loanClosed", "STAFF_LOAN_CLOSED");
        TYPE_BY_OBJECT_ACTION.put("loan:loanRescheduled", "STAFF_LOAN_RESCHEDULED");
        TYPE_BY_OBJECT_ACTION.put("loan:repaymentMade", "STAFF_LOAN_REPAYMENT");
        TYPE_BY_OBJECT_ACTION.put("loanProduct:created", "STAFF_LOAN_PRODUCT_CREATED");
        TYPE_BY_OBJECT_ACTION.put("savingsAccount:created", "STAFF_SAVINGS_CREATED");
        TYPE_BY_OBJECT_ACTION.put("savingsAccount:closed", "STAFF_SAVINGS_CLOSED");
        TYPE_BY_OBJECT_ACTION.put("shareAccount:created", "STAFF_SHARE_ACCOUNT_CREATED");
        TYPE_BY_OBJECT_ACTION.put("shareAccount:approved", "STAFF_SHARE_ACCOUNT_APPROVED");
    }

    private final WhatsAppMessageService whatsAppMessageService;
    private final AppUserRepository appUserRepository;

    @Autowired
    public WhatsAppStaffNotificationService(final WhatsAppMessageService whatsAppMessageService,
            final AppUserRepository appUserRepository) {
        this.whatsAppMessageService = whatsAppMessageService;
        this.appUserRepository = appUserRepository;
    }

    public void sendToUsers(final Collection<Long> userIds, final String objectType, final String action, final String notificationContent) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        final String typeCode = TYPE_BY_OBJECT_ACTION.get(objectType + ":" + action);
        if (typeCode == null) {
            return;
        }
        final Map<String, Object> params = new HashMap<>();
        params.put("content", notificationContent == null ? "" : notificationContent);
        params.put("objectType", objectType);
        params.put("action", action);
        for (final Long userId : userIds) {
            try {
                final AppUser user = this.appUserRepository.findById(userId).orElse(null);
                if (user == null) {
                    continue;
                }
                final Staff staff = user.getStaff();
                if (staff == null) {
                    continue;
                }
                this.whatsAppMessageService.enqueueStaffMessage(typeCode, staff, user, params);
            } catch (final Exception e) {
                logger.warn("Staff WhatsApp notification failed for user {}: {}", userId, e.getMessage());
            }
        }
    }
}
