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

-- V322_1__scheduled_email_campaign.sql never added previous_run_status, but
-- EmailCampaign.java has always mapped that column, so every query against
-- scheduled_email_campaign fails with "Unknown column 'previous_run_status'".
-- Some tenants already got the column from a manual hotfix, so this must
-- tolerate it already being there (MySQL 5.5 has no ADD COLUMN IF NOT EXISTS).

delimiter //
create procedure add_previous_run_status_if_missing()
begin
	if not exists (
		select 1 from information_schema.columns
		where table_schema = database()
			and table_name = 'scheduled_email_campaign'
			and column_name = 'previous_run_status'
	) then
		alter table `scheduled_email_campaign`
			add column `previous_run_status` varchar(10) null default null after `last_trigger_date`;
	end if;
end //
delimiter ;

call add_previous_run_status_if_missing();

drop procedure if exists add_previous_run_status_if_missing;
