package com.sbn.compliance;

import com.sbn.item.ItemInfo;
import com.sbn.item.ItemQuery;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.NotFoundException;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Per-item release rules for finished goods: BPOM metadata and QA release. */
@Service
class ReleaseRuleService {

    static final int MAX_PATTERN = 200;
    static final int MAX_REG_NO = 40;

    private final ReleaseRuleStore store;
    private final ItemQuery items;

    ReleaseRuleService(ReleaseRuleStore store, ItemQuery items) {
        this.store = store;
        this.items = items;
    }

    @Transactional
    ReleaseRules save(UUID itemId, boolean bpomRequired, boolean qaReleaseRequired, String regNo, String pattern) {
        return save(itemId, bpomRequired, qaReleaseRequired, regNo, pattern, null, null);
    }

    @Transactional
    ReleaseRules save(UUID itemId, boolean bpomRequired, boolean qaReleaseRequired, String regNo, String pattern,
                      java.time.LocalDate validFrom, java.time.LocalDate validUntil) {
        if (validFrom != null && validUntil != null && validUntil.isBefore(validFrom)) {
            throw new BusinessRuleException("BPOM_VALIDITY_INVALID", "BPOM registration ends before it starts");
        }
        ItemInfo item = items.find(itemId).orElseThrow(() -> new NotFoundException("Item not found"));
        if ((bpomRequired || qaReleaseRequired) && !item.lotTracked()) {
            throw new BusinessRuleException("RELEASE_RULE_NEEDS_LOT_TRACKING",
                    "Item " + item.code() + " is not lot tracked; turn on lot tracking first so its output lots can be held");
        }
        String reg = regNo == null || regNo.isBlank() ? null : regNo.trim();
        if (reg != null && reg.length() > MAX_REG_NO) {
            throw new BusinessRuleException("BPOM_REG_NO_INVALID", "BPOM registration number is longer than " + MAX_REG_NO + " characters");
        }
        if (bpomRequired && reg == null) {
            throw new BusinessRuleException("BPOM_REG_NO_REQUIRED", "A BPOM registration number is required when BPOM is required");
        }
        String pat = pattern == null || pattern.isBlank() ? null : pattern.trim();
        if (pat != null) {
            if (pat.length() > MAX_PATTERN) {
                throw new BusinessRuleException("BATCH_PATTERN_INVALID", "Batch code pattern is longer than " + MAX_PATTERN + " characters");
            }
            try {
                Pattern.compile(pat);
            } catch (PatternSyntaxException e) {
                throw new BusinessRuleException("BATCH_PATTERN_INVALID", "Batch code pattern is not a valid regular expression");
            }
        }
        ReleaseRules rules = new ReleaseRules(itemId, bpomRequired, qaReleaseRequired, reg, pat, validFrom, validUntil);
        store.upsert(rules);
        return rules;
    }

    @Transactional(readOnly = true)
    Optional<ReleaseRules> find(UUID itemId) {
        return store.find(itemId);
    }
}
