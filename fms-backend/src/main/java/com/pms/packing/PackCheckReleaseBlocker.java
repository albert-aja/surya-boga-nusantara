package com.pms.packing;

import com.pms.platform.compliance.LotReleaseBlocker;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Whatever route is used (QA release, QC pass, NCR), a lot whose latest pack check is blocking cannot become AVAILABLE. */
@Service
class PackCheckReleaseBlocker implements LotReleaseBlocker {

    private final PackCheckStore store;
    private final LotLookup lots;

    PackCheckReleaseBlocker(PackCheckStore store, LotLookup lots) {
        this.store = store;
        this.lots = lots;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> blockReason(UUID lotId) {
        if (lots.find(lotId).isEmpty()) return Optional.empty();
        for (String type : List.of(PackCheckService.NET_WEIGHT, PackCheckService.MAP)) {
            Optional<PackCheck> latest = store.latest(lotId, type);
            if (latest.isPresent() && latest.get().blocking()) {
                return Optional.of("Pack-out check " + type + " is blocking (" + latest.get().flagCodes() + "); record a passing check first");
            }
        }
        return Optional.empty();
    }
}
