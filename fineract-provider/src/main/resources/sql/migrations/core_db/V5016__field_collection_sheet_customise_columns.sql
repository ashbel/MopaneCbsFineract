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

-- Narrow Field Collection Sheet columns to the field-officer Excel layout,
-- keeping Loan Number first so officers can tell multiple loans apart.
UPDATE `stretchy_report`
SET `report_sql` = 'SELECT
  l.account_no AS `Loan Number`,
  IFNULL(c.display_name, g.display_name) AS `Client Name`,
  c.mobile_no AS `Client Phone Number`,
  ROUND(l.principal_amount, 2) AS `Principal`,
  ROUND(l.principal_outstanding_derived, 2) AS `Principal Balance`,
  ROUND(l.interest_outstanding_derived, 2) AS `Interest Balance`,
  DATE_FORMAT(l.disbursedon_date, ''%d/%m/%Y'') AS `Disbursement Date`,
  DATE_FORMAT(l.expected_maturedon_date, ''%d/%m/%Y'') AS `Maturity Date`,
  ROUND(due.installment_amount, 2) AS `Total Installment Amount`,
  ROUND(due.arrears_amount, 2) AS `Total Arrears Amount`
FROM m_loan l
LEFT JOIN m_client c ON c.id = l.client_id
LEFT JOIN m_group g ON g.id = l.group_id
JOIN m_office ounder ON ounder.id = IFNULL(c.office_id, g.office_id)
JOIN m_office o ON ounder.hierarchy LIKE CONCAT(o.hierarchy, ''%'')
  AND ounder.hierarchy LIKE CONCAT(''${currentUserHierarchy}'', ''%'')
JOIN (
  SELECT
    ls.loan_id,
    SUM(CASE WHEN ls.duedate = DATE(''${collectionDate}'') THEN
      (IFNULL(ls.principal_amount, 0) - IFNULL(ls.principal_completed_derived, 0) - IFNULL(ls.principal_writtenoff_derived, 0)
       + IFNULL(ls.interest_amount, 0) - IFNULL(ls.interest_completed_derived, 0) - IFNULL(ls.interest_writtenoff_derived, 0) - IFNULL(ls.interest_waived_derived, 0)
       + IFNULL(ls.fee_charges_amount, 0) - IFNULL(ls.fee_charges_completed_derived, 0) - IFNULL(ls.fee_charges_writtenoff_derived, 0) - IFNULL(ls.fee_charges_waived_derived, 0)
       + IFNULL(ls.penalty_charges_amount, 0) - IFNULL(ls.penalty_charges_completed_derived, 0) - IFNULL(ls.penalty_charges_writtenoff_derived, 0) - IFNULL(ls.penalty_charges_waived_derived, 0))
    ELSE 0 END) AS installment_amount,
    SUM(CASE WHEN ls.duedate < DATE(''${collectionDate}'') THEN
      (IFNULL(ls.principal_amount, 0) - IFNULL(ls.principal_completed_derived, 0) - IFNULL(ls.principal_writtenoff_derived, 0)
       + IFNULL(ls.interest_amount, 0) - IFNULL(ls.interest_completed_derived, 0) - IFNULL(ls.interest_writtenoff_derived, 0) - IFNULL(ls.interest_waived_derived, 0)
       + IFNULL(ls.fee_charges_amount, 0) - IFNULL(ls.fee_charges_completed_derived, 0) - IFNULL(ls.fee_charges_writtenoff_derived, 0) - IFNULL(ls.fee_charges_waived_derived, 0)
       + IFNULL(ls.penalty_charges_amount, 0) - IFNULL(ls.penalty_charges_completed_derived, 0) - IFNULL(ls.penalty_charges_writtenoff_derived, 0) - IFNULL(ls.penalty_charges_waived_derived, 0))
    ELSE 0 END) AS arrears_amount
  FROM m_loan_repayment_schedule ls
  WHERE ls.completed_derived = 0
    AND ls.duedate <= DATE(''${collectionDate}'')
  GROUP BY ls.loan_id
  HAVING installment_amount + arrears_amount > 0
) due ON due.loan_id = l.id
WHERE l.loan_status_id = 300
  AND o.id = ${officeId}
  AND (IFNULL(l.loan_officer_id, -10) = ${loanOfficerId} OR ${loanOfficerId} = -1)
ORDER BY `Client Name`, `Loan Number`'
WHERE `report_name` = 'Field Collection Sheet';
