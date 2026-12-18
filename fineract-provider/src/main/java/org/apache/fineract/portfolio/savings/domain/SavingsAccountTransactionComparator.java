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
package org.apache.fineract.portfolio.savings.domain;

import java.util.Comparator;

/**
 * Orders savings account transactions by transaction date, then created date, then id. This is the same order as the
 * {@code @OrderBy("dateOf, createdDate, id")} on {@link SavingsAccount}'s transactions, so a list sorted in memory
 * matches the order the account reads back from the database.
 * <p>
 * It is a total order, as {@link java.util.List#sort} requires: a missing transaction date or created date sorts after
 * any present one, and a transaction with no id yet (not saved) sorts after any saved one, as it will get a larger id
 * when it is saved. Transactions that are equal on all three keep their relative order (the sort is stable).
 */
public class SavingsAccountTransactionComparator implements Comparator<SavingsAccountTransaction> {

    private static final Comparator<SavingsAccountTransaction> ORDER = Comparator
            .comparing(SavingsAccountTransaction::transactionLocalDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(SavingsAccountTransaction::createdDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(SavingsAccountTransaction::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    @Override
    public int compare(final SavingsAccountTransaction o1, final SavingsAccountTransaction o2) {
        return ORDER.compare(o1, o2);
    }
}
