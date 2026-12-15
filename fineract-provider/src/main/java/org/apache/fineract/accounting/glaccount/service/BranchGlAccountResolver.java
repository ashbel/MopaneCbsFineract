/**
 * Resolves consolidated GL accounts to branch-level detail accounts (e.g. 1020 -> 1020-02).
 */
package org.apache.fineract.accounting.glaccount.service;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.apache.fineract.accounting.glaccount.domain.GLAccount;
import org.apache.fineract.accounting.glaccount.domain.GLAccountRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class BranchGlAccountResolver {

    private static final Set<String> EXCLUDED_GL_CODES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList("1110", "1112", "3000",
            "1223", "2020", "2021")));

    private static final Set<String> BRANCH_ONLY_GL_CODES = Collections
            .unmodifiableSet(new HashSet<>(Arrays.asList("2301", "2302", "2401", "2402", "3101", "2030", "4101", "4301", "4302", "4335",
                    "5501")));

    private static final Map<Long, String> OFFICE_SUFFIX = new HashMap<>();
    static {
        OFFICE_SUFFIX.put(1L, "01");
        OFFICE_SUFFIX.put(2L, "02");
        OFFICE_SUFFIX.put(3L, "03");
        OFFICE_SUFFIX.put(4L, "04");
        OFFICE_SUFFIX.put(5L, "05");
        OFFICE_SUFFIX.put(6L, "06");
        OFFICE_SUFFIX.put(7L, "07");
        OFFICE_SUFFIX.put(8L, "08");
        OFFICE_SUFFIX.put(9L, "09");
        OFFICE_SUFFIX.put(10L, "10");
    }

    private final GLAccountRepository glAccountRepository;

    @Autowired
    public BranchGlAccountResolver(final GLAccountRepository glAccountRepository) {
        this.glAccountRepository = glAccountRepository;
    }

    public GLAccount resolveForOffice(final GLAccount account, final Long officeId) {
        if (account == null || officeId == null) {
            return account;
        }
        final String glCode = account.getGlCode();
        if (glCode == null || glCode.contains("-") || EXCLUDED_GL_CODES.contains(glCode)) {
            return account;
        }
        if (BRANCH_ONLY_GL_CODES.contains(glCode) && officeId == 1L) {
            return account;
        }
        final String suffix = OFFICE_SUFFIX.get(officeId);
        if (suffix == null) {
            return account;
        }
        final GLAccount branchAccount = this.glAccountRepository.findByGlCode(glCode + "-" + suffix);
        return branchAccount != null ? branchAccount : account;
    }
}