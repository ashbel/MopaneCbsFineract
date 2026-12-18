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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.persistence.OrderBy;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Random;
import org.apache.fineract.infrastructure.core.domain.AbstractPersistableCustom;
import org.apache.fineract.organisation.monetary.domain.Money;
import org.joda.time.LocalDate;
import org.junit.Test;

/**
 * The comparator sorts an account's transactions before balances, running balances and interest postings are
 * computed. It used to treat same-day transactions with different created dates as equal while ordering those with the
 * same created date by id, which is not transitive: the sort could throw "Comparison method violates its general
 * contract!", and the interest-posting job then failed for that account.
 */
public class SavingsAccountTransactionComparatorTest {

    // Money.of needs the tenant's rounding mode; the comparator never looks at the amount
    private static final Money TEN = mock(Money.class);

    static {
        when(TEN.getAmount()).thenReturn(BigDecimal.TEN);
    }

    private static final LocalDate DAY = new LocalDate(2026, 3, 31);

    private final Comparator<SavingsAccountTransaction> comparator = new SavingsAccountTransactionComparator();

    @Test
    public void ordersByTransactionDateThenCreatedDateThenId() {
        final SavingsAccountTransaction earlierDay = txn(DAY.minusDays(1), 900L, 99L);
        final SavingsAccountTransaction firstCreated = txn(DAY, 100L, 7L);
        final SavingsAccountTransaction sameCreatedLowId = txn(DAY, 200L, 3L);
        final SavingsAccountTransaction sameCreatedHighId = txn(DAY, 200L, 5L);
        final SavingsAccountTransaction sameCreatedUnsaved = txn(DAY, 200L, null);
        final SavingsAccountTransaction lastCreated = txn(DAY, 300L, 1L);
        final SavingsAccountTransaction laterDay = txn(DAY.plusDays(1), 0L, 2L);

        final List<SavingsAccountTransaction> expected = List.of(earlierDay, firstCreated, sameCreatedLowId, sameCreatedHighId,
                sameCreatedUnsaved, lastCreated, laterDay);
        final List<SavingsAccountTransaction> sorted = new ArrayList<>(expected);
        Collections.reverse(sorted);
        sorted.sort(this.comparator);

        assertEquals(expected, sorted);
    }

    @Test
    public void missingCreatedDateSortsLast() {
        final SavingsAccountTransaction noCreatedDate = txn(DAY, null, 1L);
        final SavingsAccountTransaction created = txn(DAY, 100L, 2L);

        assertTrue(this.comparator.compare(created, noCreatedDate) < 0);
        assertTrue(this.comparator.compare(noCreatedDate, created) > 0);
        assertEquals(0, this.comparator.compare(txn(DAY, null, null), txn(DAY, null, null)));
    }

    /** The order must be the one the account loads its transactions in, or a reload reorders same-day rows. */
    @Test
    public void matchesTheOrderTheAccountLoadsTransactionsIn() throws Exception {
        final OrderBy orderBy = SavingsAccount.class.getDeclaredField("transactions").getAnnotation(OrderBy.class);
        assertEquals("dateOf, createdDate, id", orderBy.value());
    }

    /** The old comparator: a < b and a == c == b, so it was not a total order. */
    @Test
    public void oldComparatorWasNotTransitive() {
        final SavingsAccountTransaction a = txn(DAY, 100L, 1L);
        final SavingsAccountTransaction b = txn(DAY, 100L, 2L);
        final SavingsAccountTransaction c = txn(DAY, 200L, 3L);

        assertTrue(LEGACY.compare(a, b) < 0);
        assertEquals(0, LEGACY.compare(a, c));
        assertEquals(0, LEGACY.compare(c, b));

        assertTrue(this.comparator.compare(a, b) < 0);
        assertTrue(this.comparator.compare(b, c) < 0);
        assertTrue(this.comparator.compare(a, c) < 0);
    }

    /**
     * Same-day transactions with a mix of equal and different created dates and ids: the old comparator makes
     * {@code List.sort} throw for some of these shuffles, the new one sorts all of them into the same order.
     */
    @Test
    public void sortsSameDayTransactionsThatBrokeTheOldComparator() {
        final List<SavingsAccountTransaction> transactions = sameDayFixture();
        final List<SavingsAccountTransaction> expected = new ArrayList<>(transactions);
        expected.sort(this.comparator);
        assertSorted(expected);

        int legacyFailures = 0;
        for (long seed = 0; seed < 200; seed++) {
            final List<SavingsAccountTransaction> shuffled = new ArrayList<>(transactions);
            Collections.shuffle(shuffled, new Random(seed));

            final List<SavingsAccountTransaction> legacySorted = new ArrayList<>(shuffled);
            try {
                legacySorted.sort(LEGACY);
            } catch (final IllegalArgumentException e) {
                assertEquals("Comparison method violates its general contract!", e.getMessage());
                legacyFailures++;
            }

            shuffled.sort(this.comparator);
            assertSorted(shuffled);
            assertEquals("seed " + seed, keys(expected), keys(shuffled));
        }
        assertTrue("the fixture should break the old comparator", legacyFailures > 0);
    }

    /** Property check: sign antisymmetry and transitivity over random transactions with many ties and nulls. */
    @Test
    public void isATotalOrderOverRandomTransactions() {
        final Random random = new Random(20261218L);
        for (int round = 0; round < 200; round++) {
            final List<SavingsAccountTransaction> sample = new ArrayList<>();
            for (int i = 0; i < 30; i++) {
                sample.add(randomTxn(random));
            }
            for (final SavingsAccountTransaction x : sample) {
                assertEquals(0, this.comparator.compare(x, x));
                for (final SavingsAccountTransaction y : sample) {
                    final int xy = Integer.signum(this.comparator.compare(x, y));
                    assertEquals(-xy, Integer.signum(this.comparator.compare(y, x)));
                    for (final SavingsAccountTransaction z : sample) {
                        final int yz = Integer.signum(this.comparator.compare(y, z));
                        final int xz = Integer.signum(this.comparator.compare(x, z));
                        if (xy <= 0 && yz <= 0 && xz > 0) {
                            fail("not transitive: " + key(x) + " <= " + key(y) + " <= " + key(z) + " but " + key(x) + " > " + key(z));
                        }
                        if (xy == 0 && Integer.signum(this.comparator.compare(x, z)) != yz) {
                            fail("equal elements compare differently: " + key(x) + ", " + key(y) + " against " + key(z));
                        }
                    }
                }
            }
            final List<SavingsAccountTransaction> large = new ArrayList<>();
            for (int i = 0; i < 500; i++) {
                large.add(randomTxn(random));
            }
            large.sort(this.comparator);
            assertSorted(large);
        }
    }

    private static List<SavingsAccountTransaction> sameDayFixture() {
        final List<SavingsAccountTransaction> transactions = new ArrayList<>();
        long id = 1;
        for (int i = 0; i < 300; i++) {
            // a few created dates shared by several transactions, ids not in created-date order, some not saved yet
            final long createdMillis = 1000L * (i % 7);
            final Long txnId = i % 11 == 0 ? null : Long.valueOf((id++ * 37) % 1009);
            transactions.add(txn(DAY, createdMillis, txnId));
        }
        return transactions;
    }

    private static SavingsAccountTransaction randomTxn(final Random random) {
        final LocalDate date = DAY.plusDays(random.nextInt(3));
        final int created = random.nextInt(5);
        final int id = random.nextInt(6);
        return txn(date, created == 0 ? null : Long.valueOf(created * 1000L), id == 0 ? null : Long.valueOf(id));
    }

    private void assertSorted(final List<SavingsAccountTransaction> list) {
        for (int i = 1; i < list.size(); i++) {
            assertTrue("out of order at " + i + ": " + key(list.get(i - 1)) + " then " + key(list.get(i)),
                    this.comparator.compare(list.get(i - 1), list.get(i)) <= 0);
        }
    }

    private static List<String> keys(final List<SavingsAccountTransaction> list) {
        final List<String> keys = new ArrayList<>();
        for (final SavingsAccountTransaction t : list) {
            keys.add(key(t));
        }
        return keys;
    }

    private static String key(final SavingsAccountTransaction t) {
        return t.transactionLocalDate() + "/" + (t.createdDate() == null ? null : t.createdDate().getTime()) + "/" + t.getId();
    }

    private static SavingsAccountTransaction txn(final LocalDate date, final Long createdMillis, final Long id) {
        final SavingsAccountTransaction transaction = SavingsAccountTransaction.deposit(null, null, null, date, TEN,
                createdMillis == null ? null : new Date(createdMillis), null);
        if (id != null) {
            try {
                final Field idField = AbstractPersistableCustom.class.getDeclaredField("id");
                idField.setAccessible(true);
                idField.set(transaction, id);
            } catch (final ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return transaction;
    }

    /** The comparator as it was before this fix, kept to show the fixture breaks it. */
    private static final Comparator<SavingsAccountTransaction> LEGACY = (o1, o2) -> {
        int compareResult = 0;
        final int comparsion = o1.transactionLocalDate().compareTo(o2.transactionLocalDate());
        if (comparsion == 0) {
            compareResult = o1.createdDate().compareTo(o2.createdDate());
            if (compareResult == 0 && o1.getId() != null && o2.getId() != null) {
                compareResult = o1.getId().compareTo(o2.getId());
            } else {
                compareResult = comparsion;
            }
        } else {
            compareResult = comparsion;
        }
        return compareResult;
    };
}
