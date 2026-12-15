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

-- Retry a command up to 3 times when it hits an optimistic-lock or lock-acquisition conflict
-- (PortfolioCommandSourceWritePlatformServiceImpl). With the old default of 0, two concurrent writes to the same
-- account (e.g. two repayments on one loan) failed the second request outright. Each retry runs the whole command
-- again in a new transaction against freshly read data. Tenants that set their own non-zero value keep it.
ALTER TABLE `tenant_server_connections` ALTER COLUMN `deadlock_max_retries` SET DEFAULT 3;

UPDATE `tenant_server_connections` SET `deadlock_max_retries` = 3
WHERE `deadlock_max_retries` IS NULL OR `deadlock_max_retries` = 0;
