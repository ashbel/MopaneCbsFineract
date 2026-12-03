--
-- Licensed to the Apache Software Foundation (ASF) under one
-- or more contributor license agreements. See the NOTICE file
-- distributed with this work for additional information
-- regarding copyright ownership. The ASF licenses this file
-- to you under the Apache License, Version 2.0 (the
-- "License"); you may not use this file except in compliance
-- with the License. You may obtain a copy of the License at
--
-- http://www.apache.org/licenses/LICENSE-2.0
--
-- Unless required by applicable law or agreed to in writing,
-- software distributed under the License is distributed on an
-- "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
-- KIND, either express or implied. See the License for the
-- specific language governing permissions and limitations
-- under the License.
--

INSERT INTO `c_external_service` (`name`)
SELECT 'WHATSAPP' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `c_external_service` WHERE `name` = 'WHATSAPP');

INSERT INTO `c_external_service_properties` (`name`, `value`, `external_service_id`)
SELECT p.name, p.value, es.id
FROM `c_external_service` es
JOIN (
  SELECT 'phone_number_id' AS name, '' AS value UNION ALL
  SELECT 'access_token', '' UNION ALL
  SELECT 'graph_api_base_url', 'https://graph.facebook.com' UNION ALL
  SELECT 'graph_api_version', 'v21.0' UNION ALL
  SELECT 'webhook_verify_token', '' UNION ALL
  SELECT 'app_secret', '' UNION ALL
  SELECT 'default_country_code', '263'
) p
WHERE es.name = 'WHATSAPP'
  AND NOT EXISTS (
    SELECT 1 FROM `c_external_service_properties` esp
    WHERE esp.external_service_id = es.id AND esp.name = p.name
  );

ALTER TABLE `m_client`
  ADD COLUMN `notify_via_whatsapp` TINYINT(1) NOT NULL DEFAULT 0;

ALTER TABLE `m_staff`
  ADD COLUMN `notify_via_whatsapp` TINYINT(1) NOT NULL DEFAULT 0;

CREATE TABLE `m_whatsapp_notification_type` (
  `id` BIGINT(20) NOT NULL AUTO_INCREMENT,
  `code` VARCHAR(100) NOT NULL,
  `display_name` VARCHAR(200) NOT NULL,
  `audience` VARCHAR(20) NOT NULL,
  `enabled` TINYINT(1) NOT NULL DEFAULT 0,
  `template_name` VARCHAR(200) DEFAULT NULL,
  `template_language` VARCHAR(10) NOT NULL DEFAULT 'en',
  `template_param_keys` VARCHAR(500) DEFAULT NULL,
  `description` VARCHAR(255) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_whatsapp_notification_type_code` (`code`),
  KEY `idx_whatsapp_notification_type_audience` (`audience`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

INSERT INTO `m_whatsapp_notification_type`
  (`code`, `display_name`, `audience`, `enabled`, `template_name`, `template_language`, `template_param_keys`, `description`)
VALUES
  ('LOAN_APPROVED', 'Loan Approved', 'CLIENT', 0, NULL, 'en', 'FullName,LoanAmount,LoanAccountId', 'Client notice when a loan is approved'),
  ('LOAN_REJECTED', 'Loan Rejected', 'CLIENT', 0, NULL, 'en', 'FullName,LoanAccountId', 'Client notice when a loan is rejected'),
  ('LOAN_REPAYMENT', 'Loan Repayment', 'CLIENT', 0, NULL, 'en', 'FullName,repaymentAmount,LoanAccountId,RepaymentDate', 'Client notice when a loan repayment is made'),
  ('CLIENT_ACTIVATED', 'Client Activated', 'CLIENT', 0, NULL, 'en', 'FullName', 'Client notice when the client is activated'),
  ('CLIENT_REJECTED', 'Client Rejected', 'CLIENT', 0, NULL, 'en', 'FullName', 'Client notice when the client is rejected'),
  ('SAVINGS_ACTIVATED', 'Savings Activated', 'CLIENT', 0, NULL, 'en', 'FullName,savingsAccountNo', 'Client notice when a savings account is activated'),
  ('SAVINGS_REJECTED', 'Savings Rejected', 'CLIENT', 0, NULL, 'en', 'FullName', 'Client notice when a savings account is rejected'),
  ('SAVINGS_DEPOSIT', 'Savings Deposit', 'CLIENT', 0, NULL, 'en', 'FullName,depositAmount,savingsAccountNo,balance', 'Client notice when a savings deposit is made'),
  ('SAVINGS_WITHDRAWAL', 'Savings Withdrawal', 'CLIENT', 0, NULL, 'en', 'FullName,withdrawAmount,savingsAccountNo,balance', 'Client notice when a savings withdrawal is made'),
  ('STAFF_CLIENT_CREATED', 'Client Created', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a client is created'),
  ('STAFF_CENTER_CREATED', 'Center Created', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a center is created'),
  ('STAFF_GROUP_CREATED', 'Group Created', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a group is created'),
  ('STAFF_SAVINGS_DEPOSIT', 'Savings Deposit', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a savings deposit is made'),
  ('STAFF_SHARE_DIVIDEND', 'Share Dividend Posted', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when share dividends are posted'),
  ('STAFF_FIXED_DEPOSIT_CREATED', 'Fixed Deposit Created', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a fixed deposit is created'),
  ('STAFF_RECURRING_DEPOSIT_CREATED', 'Recurring Deposit Created', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a recurring deposit is created'),
  ('STAFF_FIXED_DEPOSIT_APPROVED', 'Fixed Deposit Approved', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a fixed deposit is approved'),
  ('STAFF_RECURRING_DEPOSIT_APPROVED', 'Recurring Deposit Approved', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a recurring deposit is approved'),
  ('STAFF_SAVINGS_APPROVED', 'Savings Approved', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a savings account is approved'),
  ('STAFF_SAVINGS_INTEREST', 'Savings Interest Posted', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when interest is posted'),
  ('STAFF_LOAN_CREATED', 'Loan Created', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a loan is created'),
  ('STAFF_LOAN_APPROVED', 'Loan Approved', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a loan is approved'),
  ('STAFF_LOAN_CLOSED', 'Loan Closed', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a loan is closed'),
  ('STAFF_LOAN_RESCHEDULED', 'Loan Rescheduled', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a loan is rescheduled'),
  ('STAFF_LOAN_REPAYMENT', 'Loan Repayment', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a loan repayment is made'),
  ('STAFF_LOAN_PRODUCT_CREATED', 'Loan Product Created', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a loan product is created'),
  ('STAFF_SAVINGS_CREATED', 'Savings Created', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a savings account is created'),
  ('STAFF_SAVINGS_CLOSED', 'Savings Closed', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a savings account is closed'),
  ('STAFF_SHARE_ACCOUNT_CREATED', 'Share Account Created', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a share account is created'),
  ('STAFF_SHARE_ACCOUNT_APPROVED', 'Share Account Approved', 'STAFF', 0, NULL, 'en', 'content', 'Staff notice when a share account is approved');

CREATE TABLE `m_whatsapp_messages_outbound` (
  `id` BIGINT(20) NOT NULL AUTO_INCREMENT,
  `notification_type_id` BIGINT(20) NOT NULL,
  `audience` VARCHAR(20) NOT NULL,
  `client_id` BIGINT(20) DEFAULT NULL,
  `staff_id` BIGINT(20) DEFAULT NULL,
  `appuser_id` BIGINT(20) DEFAULT NULL,
  `mobile_no` VARCHAR(50) NOT NULL,
  `template_name` VARCHAR(200) NOT NULL,
  `template_language` VARCHAR(10) NOT NULL DEFAULT 'en',
  `payload_json` TEXT DEFAULT NULL,
  `status_enum` INT(11) NOT NULL,
  `wamid` VARCHAR(255) DEFAULT NULL,
  `error_code` VARCHAR(50) DEFAULT NULL,
  `error_message` VARCHAR(500) DEFAULT NULL,
  `submittedon_date` DATETIME NOT NULL,
  `sent_on_date` DATETIME DEFAULT NULL,
  `delivered_on_date` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_whatsapp_outbound_status` (`status_enum`),
  KEY `idx_whatsapp_outbound_wamid` (`wamid`),
  KEY `idx_whatsapp_outbound_client` (`client_id`),
  KEY `idx_whatsapp_outbound_staff` (`staff_id`),
  CONSTRAINT `fk_whatsapp_outbound_type` FOREIGN KEY (`notification_type_id`) REFERENCES `m_whatsapp_notification_type` (`id`),
  CONSTRAINT `fk_whatsapp_outbound_client` FOREIGN KEY (`client_id`) REFERENCES `m_client` (`id`),
  CONSTRAINT `fk_whatsapp_outbound_staff` FOREIGN KEY (`staff_id`) REFERENCES `m_staff` (`id`),
  CONSTRAINT `fk_whatsapp_outbound_appuser` FOREIGN KEY (`appuser_id`) REFERENCES `m_appuser` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

INSERT INTO `job` (`name`, `display_name`, `cron_expression`, `create_time`, `task_priority`, `group_name`,
  `previous_run_start_time`, `next_run_time`, `job_key`, `initializing_errorlog`, `is_active`,
  `currently_running`, `updates_allowed`, `scheduler_group`, `is_misfired`)
SELECT 'Send WhatsApp Messages', 'Send WhatsApp Messages', '0 0/5 * 1/1 * ? *', NOW(), 2, NULL,
  NULL, NULL, 'Send WhatsApp Messages1 _ DEFAULT', NULL, 1, 0, 1, 0, 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `job` WHERE `name` = 'Send WhatsApp Messages');

INSERT INTO `m_permission` (`grouping`, `code`, `entity_name`, `action_name`, `can_maker_checker`)
SELECT 'organisation', p.code, p.entity_name, p.action_name, p.can_maker_checker
FROM (
  SELECT 'READ_WHATSAPP' AS code, 'WHATSAPP' AS entity_name, 'READ' AS action_name, 0 AS can_maker_checker UNION ALL
  SELECT 'UPDATE_WHATSAPP', 'WHATSAPP', 'UPDATE', 0
) p
WHERE NOT EXISTS (SELECT 1 FROM `m_permission` mp WHERE mp.code = p.code);
