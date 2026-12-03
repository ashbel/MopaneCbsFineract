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

-- Permissions the UI and command layer already check, which were never inserted.
-- Each new permission is granted to roles that already hold the related action,
-- so those roles keep the access the screen was meant to give them.

INSERT INTO m_permission (grouping, code, entity_name, action_name, can_maker_checker)
SELECT 'transaction_savings', 'POSTINTERESTASONDATE_SAVINGSACCOUNT', 'SAVINGSACCOUNT', 'POSTINTERESTASONDATE', 1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM m_permission mp WHERE mp.code = 'POSTINTERESTASONDATE_SAVINGSACCOUNT');

INSERT INTO m_permission (grouping, code, entity_name, action_name, can_maker_checker)
SELECT 'transaction_savings', 'POSTINTERESTASONDATE_SAVINGSACCOUNT_CHECKER', 'SAVINGSACCOUNT', 'POSTINTERESTASONDATE_CHECKER', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM m_permission mp WHERE mp.code = 'POSTINTERESTASONDATE_SAVINGSACCOUNT_CHECKER');

INSERT INTO m_permission (grouping, code, entity_name, action_name, can_maker_checker)
SELECT 'cash_mgmt', 'READ_TELLER', 'TELLER', 'READ', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM m_permission mp WHERE mp.code = 'READ_TELLER');

INSERT INTO m_permission (grouping, code, entity_name, action_name, can_maker_checker)
SELECT 'authorisation', 'READ_ADHOC', 'ADHOC', 'READ', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM m_permission mp WHERE mp.code = 'READ_ADHOC');

INSERT INTO m_permission (grouping, code, entity_name, action_name, can_maker_checker)
SELECT 'SHAREPRODUCT', 'READ_SHAREPRODUCT', 'SHAREPRODUCT', 'READ', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM m_permission mp WHERE mp.code = 'READ_SHAREPRODUCT');

INSERT INTO m_permission (grouping, code, entity_name, action_name, can_maker_checker)
SELECT 'SHAREACCOUNT', 'READ_SHAREACCOUNT', 'SHAREACCOUNT', 'READ', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM m_permission mp WHERE mp.code = 'READ_SHAREACCOUNT');

INSERT INTO m_permission (grouping, code, entity_name, action_name, can_maker_checker)
SELECT 'portfolio', 'READ_FAMILYMEMBERS', 'FAMILYMEMBERS', 'READ', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM m_permission mp WHERE mp.code = 'READ_FAMILYMEMBERS');

INSERT INTO m_permission (grouping, code, entity_name, action_name, can_maker_checker)
SELECT 'configuration', 'READ_CREDITBUREAU', 'CREDITBUREAU', 'READ', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM m_permission mp WHERE mp.code = 'READ_CREDITBUREAU');

INSERT INTO m_role_permission (role_id, permission_id)
SELECT src.role_id, src.permission_id
FROM (
    SELECT DISTINCT rp.role_id, newp.id AS permission_id
    FROM m_role_permission rp
    JOIN m_permission oldp ON oldp.id = rp.permission_id AND oldp.code = 'POSTINTEREST_SAVINGSACCOUNT'
    JOIN m_permission newp ON newp.code = 'POSTINTERESTASONDATE_SAVINGSACCOUNT'
) src
WHERE NOT EXISTS (
    SELECT 1 FROM m_role_permission x WHERE x.role_id = src.role_id AND x.permission_id = src.permission_id
);

INSERT INTO m_role_permission (role_id, permission_id)
SELECT src.role_id, src.permission_id
FROM (
    SELECT DISTINCT rp.role_id, newp.id AS permission_id
    FROM m_role_permission rp
    JOIN m_permission oldp ON oldp.id = rp.permission_id AND oldp.code = 'POSTINTEREST_SAVINGSACCOUNT_CHECKER'
    JOIN m_permission newp ON newp.code = 'POSTINTERESTASONDATE_SAVINGSACCOUNT_CHECKER'
) src
WHERE NOT EXISTS (
    SELECT 1 FROM m_role_permission x WHERE x.role_id = src.role_id AND x.permission_id = src.permission_id
);

INSERT INTO m_role_permission (role_id, permission_id)
SELECT src.role_id, src.permission_id
FROM (
    SELECT DISTINCT rp.role_id, newp.id AS permission_id
    FROM m_role_permission rp
    JOIN m_permission oldp ON oldp.id = rp.permission_id AND oldp.entity_name = 'TELLER'
    JOIN m_permission newp ON newp.code = 'READ_TELLER'
) src
WHERE NOT EXISTS (
    SELECT 1 FROM m_role_permission x WHERE x.role_id = src.role_id AND x.permission_id = src.permission_id
);

INSERT INTO m_role_permission (role_id, permission_id)
SELECT src.role_id, src.permission_id
FROM (
    SELECT DISTINCT rp.role_id, newp.id AS permission_id
    FROM m_role_permission rp
    JOIN m_permission oldp ON oldp.id = rp.permission_id AND oldp.entity_name = 'ADHOC'
    JOIN m_permission newp ON newp.code = 'READ_ADHOC'
) src
WHERE NOT EXISTS (
    SELECT 1 FROM m_role_permission x WHERE x.role_id = src.role_id AND x.permission_id = src.permission_id
);

INSERT INTO m_role_permission (role_id, permission_id)
SELECT src.role_id, src.permission_id
FROM (
    SELECT DISTINCT rp.role_id, newp.id AS permission_id
    FROM m_role_permission rp
    JOIN m_permission oldp ON oldp.id = rp.permission_id AND oldp.entity_name = 'SHAREPRODUCT'
    JOIN m_permission newp ON newp.code = 'READ_SHAREPRODUCT'
) src
WHERE NOT EXISTS (
    SELECT 1 FROM m_role_permission x WHERE x.role_id = src.role_id AND x.permission_id = src.permission_id
);

INSERT INTO m_role_permission (role_id, permission_id)
SELECT src.role_id, src.permission_id
FROM (
    SELECT DISTINCT rp.role_id, newp.id AS permission_id
    FROM m_role_permission rp
    JOIN m_permission oldp ON oldp.id = rp.permission_id AND oldp.entity_name = 'SHAREACCOUNT'
    JOIN m_permission newp ON newp.code = 'READ_SHAREACCOUNT'
) src
WHERE NOT EXISTS (
    SELECT 1 FROM m_role_permission x WHERE x.role_id = src.role_id AND x.permission_id = src.permission_id
);

INSERT INTO m_role_permission (role_id, permission_id)
SELECT src.role_id, src.permission_id
FROM (
    SELECT DISTINCT rp.role_id, newp.id AS permission_id
    FROM m_role_permission rp
    JOIN m_permission oldp ON oldp.id = rp.permission_id AND oldp.entity_name = 'FAMILYMEMBERS'
    JOIN m_permission newp ON newp.code = 'READ_FAMILYMEMBERS'
) src
WHERE NOT EXISTS (
    SELECT 1 FROM m_role_permission x WHERE x.role_id = src.role_id AND x.permission_id = src.permission_id
);

INSERT INTO m_role_permission (role_id, permission_id)
SELECT src.role_id, src.permission_id
FROM (
    SELECT DISTINCT rp.role_id, newp.id AS permission_id
    FROM m_role_permission rp
    JOIN m_permission oldp ON oldp.id = rp.permission_id AND oldp.code LIKE '%CREDITBUREAU%'
    JOIN m_permission newp ON newp.code = 'READ_CREDITBUREAU'
) src
WHERE NOT EXISTS (
    SELECT 1 FROM m_role_permission x WHERE x.role_id = src.role_id AND x.permission_id = src.permission_id
);
