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

import org.apache.fineract.infrastructure.core.service.DateUtils;
import java.util.Locale;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import jakarta.annotation.PostConstruct;

import org.apache.fineract.mopane.whatsapp.data.WhatsAppConstants;
import org.apache.fineract.organisation.office.domain.Office;
import org.apache.fineract.portfolio.client.domain.Client;
import org.apache.fineract.portfolio.common.BusinessEventNotificationConstants;
import org.apache.fineract.portfolio.common.BusinessEventNotificationConstants.BUSINESS_ENTITY;
import org.apache.fineract.portfolio.common.BusinessEventNotificationConstants.BUSINESS_EVENTS;
import org.apache.fineract.portfolio.common.service.BusinessEventListner;
import org.apache.fineract.portfolio.common.service.BusinessEventNotifierService;
import org.apache.fineract.portfolio.group.domain.Group;
import org.apache.fineract.portfolio.group.domain.GroupRepository;
import org.apache.fineract.portfolio.loanaccount.domain.Loan;
import org.apache.fineract.portfolio.loanaccount.domain.LoanTransaction;
import org.apache.fineract.portfolio.savings.domain.SavingsAccount;
import org.apache.fineract.portfolio.savings.domain.SavingsAccountTransaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class WhatsAppCampaignDomainService {

    private static final Logger logger = LoggerFactory.getLogger(WhatsAppCampaignDomainService.class);

    private final BusinessEventNotifierService businessEventNotifierService;
    private final WhatsAppMessageService whatsAppMessageService;
    private final GroupRepository groupRepository;

    @Autowired
    public WhatsAppCampaignDomainService(final BusinessEventNotifierService businessEventNotifierService,
            final WhatsAppMessageService whatsAppMessageService, final GroupRepository groupRepository) {
        this.businessEventNotifierService = businessEventNotifierService;
        this.whatsAppMessageService = whatsAppMessageService;
        this.groupRepository = groupRepository;
    }

    @PostConstruct
    public void addListeners() {
        this.businessEventNotifierService.addBusinessEventPostListners(BUSINESS_EVENTS.LOAN_APPROVED, new LoanApprovedListener());
        this.businessEventNotifierService.addBusinessEventPostListners(BUSINESS_EVENTS.LOAN_REJECTED, new LoanRejectedListener());
        this.businessEventNotifierService.addBusinessEventPostListners(BUSINESS_EVENTS.LOAN_MAKE_REPAYMENT, new LoanRepaymentListener());
        this.businessEventNotifierService.addBusinessEventPostListners(BUSINESS_EVENTS.CLIENTS_ACTIVATE, new ClientActivatedListener());
        this.businessEventNotifierService.addBusinessEventPostListners(BUSINESS_EVENTS.CLIENTS_REJECT, new ClientRejectedListener());
        this.businessEventNotifierService.addBusinessEventPostListners(BUSINESS_EVENTS.SAVINGS_ACTIVATE, new SavingsActivatedListener());
        this.businessEventNotifierService.addBusinessEventPostListners(BUSINESS_EVENTS.SAVINGS_REJECT, new SavingsRejectedListener());
        this.businessEventNotifierService.addBusinessEventPostListners(BUSINESS_EVENTS.SAVINGS_DEPOSIT, new SavingsTransactionListener(true));
        this.businessEventNotifierService.addBusinessEventPostListners(BUSINESS_EVENTS.SAVINGS_WITHDRAWAL,
                new SavingsTransactionListener(false));
    }

    private void notifyLoanClients(final Loan loan, final String typeCode, final Map<String, Object> extraParams) {
        for (final Client client : clientsForLoan(loan)) {
            final Map<String, Object> params = loanParams(loan, client);
            if (extraParams != null) {
                params.putAll(extraParams);
            }
            this.whatsAppMessageService.enqueueClientMessage(typeCode, client, params);
        }
    }

    private Set<Client> clientsForLoan(final Loan loan) {
        final Set<Client> clients = new HashSet<>();
        try {
            if (loan.isGroupLoan() && loan.getGroupId() != null) {
                final Group group = this.groupRepository.findById(loan.getGroupId()).orElse(null);
                if (group != null && group.getClientMembers() != null) {
                    clients.addAll(group.getClientMembers());
                }
            } else if (loan.client() != null) {
                clients.add(loan.client());
            }
        } catch (final Exception e) {
            logger.debug("Unable to resolve clients for WhatsApp loan event: {}", e.getMessage());
        }
        return clients;
    }

    private Map<String, Object> loanParams(final Loan loan, final Client client) {
        final Map<String, Object> params = clientParams(client);
        params.put("loanId", loan.getId());
        params.put("LoanAccountId", loan.getAccountNumber());
        if (loan.getPrincpal() != null) {
            params.put("LoanAmount", String.valueOf(loan.getPrincpal().getAmount()));
        }
        return params;
    }

    private Map<String, Object> clientParams(final Client client) {
        final Map<String, Object> params = new HashMap<>();
        params.put("id", client.getId());
        params.put("firstname", client.getFirstname());
        params.put("middlename", client.getMiddlename());
        params.put("lastname", client.getLastname());
        params.put("FullName", client.getDisplayName());
        params.put("mobileNo", client.mobileNo());
        final Office office = client.getOffice();
        if (office != null) {
            params.put("officeId", office.getId());
        }
        return params;
    }

    private Map<String, Object> savingsParams(final SavingsAccount savingsAccount, final Client client) {
        final Map<String, Object> params = clientParams(client);
        params.put("savingsId", savingsAccount.getId());
        params.put("savingsAccountNo", savingsAccount.getAccountNumber());
        if (savingsAccount.getWithdrawableBalance() != null) {
            params.put("balance", String.valueOf(savingsAccount.getWithdrawableBalance()));
        }
        return params;
    }

    private abstract class Adapter implements BusinessEventListner {
        @Override
        public void businessEventToBeExecuted(final Map<BUSINESS_ENTITY, Object> businessEventEntity) {}
    }

    private class LoanApprovedListener extends Adapter {
        @Override
        public void businessEventWasExecuted(final Map<BUSINESS_ENTITY, Object> businessEventEntity) {
            final Object entity = businessEventEntity.get(BusinessEventNotificationConstants.BUSINESS_ENTITY.LOAN);
            if (entity instanceof Loan) {
                notifyLoanClients((Loan) entity, WhatsAppConstants.TYPE_LOAN_APPROVED, null);
            }
        }
    }

    private class LoanRejectedListener extends Adapter {
        @Override
        public void businessEventWasExecuted(final Map<BUSINESS_ENTITY, Object> businessEventEntity) {
            final Object entity = businessEventEntity.get(BusinessEventNotificationConstants.BUSINESS_ENTITY.LOAN);
            if (entity instanceof Loan) {
                notifyLoanClients((Loan) entity, WhatsAppConstants.TYPE_LOAN_REJECTED, null);
            }
        }
    }

    private class LoanRepaymentListener extends Adapter {
        @Override
        public void businessEventWasExecuted(final Map<BUSINESS_ENTITY, Object> businessEventEntity) {
            final Object entity = businessEventEntity.get(BusinessEventNotificationConstants.BUSINESS_ENTITY.LOAN_TRANSACTION);
            if (entity instanceof LoanTransaction) {
                final LoanTransaction transaction = (LoanTransaction) entity;
                final Loan loan = transaction.getLoan();
                final Map<String, Object> extra = new HashMap<>();
                extra.put("repaymentAmount", String.valueOf(transaction.getAmount(loan.getCurrency()).getAmount()));
                extra.put("LoanOutstanding", String.valueOf(transaction.getOutstandingLoanBalance()));
                extra.put("RepaymentDate", DateUtils.formatJavaLocalDate(DateUtils.toJavaLocalDateTime(transaction.getCreatedDateTime()).toLocalDate(), "MMM:d:yyyy",
                        Locale.getDefault()));
                notifyLoanClients(loan, WhatsAppConstants.TYPE_LOAN_REPAYMENT, extra);
            }
        }
    }

    private class ClientActivatedListener extends Adapter {
        @Override
        public void businessEventWasExecuted(final Map<BUSINESS_ENTITY, Object> businessEventEntity) {
            final Object entity = businessEventEntity.get(BusinessEventNotificationConstants.BUSINESS_ENTITY.CLIENT);
            if (entity instanceof Client) {
                final Client client = (Client) entity;
                WhatsAppCampaignDomainService.this.whatsAppMessageService.enqueueClientMessage(WhatsAppConstants.TYPE_CLIENT_ACTIVATED,
                        client, clientParams(client));
            }
        }
    }

    private class ClientRejectedListener extends Adapter {
        @Override
        public void businessEventWasExecuted(final Map<BUSINESS_ENTITY, Object> businessEventEntity) {
            final Object entity = businessEventEntity.get(BusinessEventNotificationConstants.BUSINESS_ENTITY.CLIENT);
            if (entity instanceof Client) {
                final Client client = (Client) entity;
                WhatsAppCampaignDomainService.this.whatsAppMessageService.enqueueClientMessage(WhatsAppConstants.TYPE_CLIENT_REJECTED,
                        client, clientParams(client));
            }
        }
    }

    private class SavingsActivatedListener extends Adapter {
        @Override
        public void businessEventWasExecuted(final Map<BUSINESS_ENTITY, Object> businessEventEntity) {
            final Object entity = businessEventEntity.get(BusinessEventNotificationConstants.BUSINESS_ENTITY.SAVING);
            if (entity instanceof SavingsAccount) {
                notifySavingsAccount((SavingsAccount) entity, WhatsAppConstants.TYPE_SAVINGS_ACTIVATED, null);
            }
        }
    }

    private class SavingsRejectedListener extends Adapter {
        @Override
        public void businessEventWasExecuted(final Map<BUSINESS_ENTITY, Object> businessEventEntity) {
            final Object entity = businessEventEntity.get(BusinessEventNotificationConstants.BUSINESS_ENTITY.SAVING);
            if (entity instanceof SavingsAccount) {
                notifySavingsAccount((SavingsAccount) entity, WhatsAppConstants.TYPE_SAVINGS_REJECTED, null);
            }
        }
    }

    private class SavingsTransactionListener extends Adapter {
        private final boolean deposit;

        SavingsTransactionListener(final boolean deposit) {
            this.deposit = deposit;
        }

        @Override
        public void businessEventWasExecuted(final Map<BUSINESS_ENTITY, Object> businessEventEntity) {
            final Object entity = businessEventEntity.get(BusinessEventNotificationConstants.BUSINESS_ENTITY.SAVINGS_TRANSACTION);
            if (entity instanceof SavingsAccountTransaction) {
                final SavingsAccountTransaction transaction = (SavingsAccountTransaction) entity;
                final SavingsAccount savingsAccount = transaction.getSavingsAccount();
                final Map<String, Object> extra = new HashMap<>();
                extra.put("depositAmount", String.valueOf(transaction.getAmount(savingsAccount.getCurrency()).getAmount()));
                extra.put("withdrawAmount", String.valueOf(transaction.getAmount(savingsAccount.getCurrency()).getAmount()));
                extra.put("balance", String.valueOf(savingsAccount.getWithdrawableBalance()));
                extra.put("transactionDate", String.valueOf(DateUtils.toJavaLocalDate(transaction.getTransactionLocalDate())));
                final String typeCode = this.deposit ? WhatsAppConstants.TYPE_SAVINGS_DEPOSIT : WhatsAppConstants.TYPE_SAVINGS_WITHDRAWAL;
                notifySavingsAccount(savingsAccount, typeCode, extra);
            }
        }
    }

    private void notifySavingsAccount(final SavingsAccount savingsAccount, final String typeCode, final Map<String, Object> extraParams) {
        final Client client = savingsAccount.getClient();
        if (client == null) {
            return;
        }
        final Map<String, Object> params = savingsParams(savingsAccount, client);
        if (extraParams != null) {
            params.putAll(extraParams);
        }
        this.whatsAppMessageService.enqueueClientMessage(typeCode, client, params);
    }
}
