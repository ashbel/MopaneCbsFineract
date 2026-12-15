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
package org.apache.fineract.portfolio.loanaccount.guarantor.domain;

import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.OneToOne;

import org.junit.Test;

/**
 * Approving a loan with two or more guarantors returned 500 ("a new object was found through a relationship that was
 * not marked cascade PERSIST: DepositAccountOnHoldTransaction"): the on-hold transaction is only reachable through
 * its funding transaction when an intermediate flush happens, so the relationship has to cascade.
 */
public class GuarantorFundingTransactionMappingTest {

    @Test
    public void onHoldTransactionIsPersistedAndMergedWithItsFundingTransaction() throws Exception {
        final OneToOne mapping = GuarantorFundingTransaction.class.getDeclaredField("depositAccountOnHoldTransaction")
                .getAnnotation(OneToOne.class);
        final List<CascadeType> cascade = Arrays.asList(mapping.cascade());

        assertTrue(cascade.toString(), cascade.contains(CascadeType.PERSIST) || cascade.contains(CascadeType.ALL));
        assertTrue(cascade.toString(), cascade.contains(CascadeType.MERGE) || cascade.contains(CascadeType.ALL));
    }
}
