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
package org.apache.fineract.portfolio.loanaccount.service;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.sql.SQLException;

import org.junit.Test;

/**
 * Creating a loan with an out-of-range value (a loan term of 999999999, from a bulk import) returned 500: the data
 * integrity handler read the root cause's own cause, which MySQL's truncation error does not have.
 */
public class LoanDataIntegrityCauseTest {

    @Test
    public void rootCauseWithoutCauseIsNotAMatch() {
        final SQLException truncation = new SQLException("Data truncation: Out of range value for column 'term_frequency'");

        assertFalse(LoanApplicationWritePlatformServiceJpaRepositoryImpl.causeMentions(truncation, "loan_account_no_UNIQUE"));
    }

    @Test
    public void rootCauseWithoutMessageIsNotAMatch() {
        assertFalse(LoanApplicationWritePlatformServiceJpaRepositoryImpl.causeMentions(new SQLException(), "loan_externalid_UNIQUE"));
    }

    @Test
    public void constraintInRootCauseOrItsCauseMatches() {
        final SQLException duplicate = new SQLException("Duplicate entry '1' for key 'loan_externalid_UNIQUE'");

        assertTrue(LoanApplicationWritePlatformServiceJpaRepositoryImpl.causeMentions(duplicate, "loan_externalid_UNIQUE"));
        assertTrue(LoanApplicationWritePlatformServiceJpaRepositoryImpl.causeMentions(new RuntimeException("wrapped", duplicate),
                "loan_externalid_UNIQUE"));
    }
}
