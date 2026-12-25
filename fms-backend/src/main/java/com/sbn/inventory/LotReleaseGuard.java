package com.sbn.inventory;

import com.sbn.platform.compliance.LotReleaseBlocker;
import com.sbn.platform.web.BusinessRuleException;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Asks every {@link LotReleaseBlocker} before a lot moves to AVAILABLE, by any route. */
@Component
class LotReleaseGuard {

    private final Supplier<Stream<LotReleaseBlocker>> blockers;

    @Autowired
    LotReleaseGuard(ObjectProvider<LotReleaseBlocker> blockers) {
        this(blockers::orderedStream);
    }

    LotReleaseGuard(Supplier<Stream<LotReleaseBlocker>> blockers) {
        this.blockers = blockers;
    }

    /** Why this lot must not be reserved or issued, if a hold says so. */
    java.util.Optional<String> useBlockReason(UUID lotId) {
        return useBlockReason(lotId, null);
    }

    java.util.Optional<String> useBlockReason(UUID lotId, UUID docId) {
        return blockers.get().map(b -> b.useBlockReason(lotId, docId)).flatMap(java.util.Optional::stream).findFirst();
    }

    boolean permitsIssue(UUID lotId, UUID docId) {
        return docId != null && blockers.get().anyMatch(b -> b.permitsIssue(lotId, docId));
    }

    java.util.Optional<String> releaseBlockReason(UUID lotId) {
        return blockers.get().map(b -> b.blockReason(lotId)).flatMap(java.util.Optional::stream).findFirst();
    }

    java.util.List<String> releaseBlockReasons(UUID lotId) {
        return blockers.get().map(b -> b.blockReason(lotId)).flatMap(java.util.Optional::stream).toList();
    }

    void requireReleasable(UUID lotId) {
        blockers.get().map(b -> b.blockReason(lotId)).flatMap(java.util.Optional::stream).findFirst().ifPresent(reason -> {
            throw new BusinessRuleException("LOT_ON_COMPLIANCE_HOLD", reason);
        });
    }
}
