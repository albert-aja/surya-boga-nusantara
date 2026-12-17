package com.pms.inventory;

import com.pms.platform.compliance.LotReleaseBlocker;
import com.pms.platform.web.BusinessRuleException;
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

    void requireReleasable(UUID lotId) {
        blockers.get().map(b -> b.blockReason(lotId)).flatMap(java.util.Optional::stream).findFirst().ifPresent(reason -> {
            throw new BusinessRuleException("LOT_ON_COMPLIANCE_HOLD", reason);
        });
    }
}
