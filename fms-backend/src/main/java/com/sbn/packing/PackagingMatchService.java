package com.sbn.packing;

import com.sbn.engine.profile.BuiltInProfiles;
import com.sbn.engine.rules.PackagingMatchInput;
import com.sbn.engine.rules.PackagingMatchRule;
import com.sbn.engine.trace.CalculationTraceReader;
import com.sbn.platform.packaging.PackMatchPort;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** The match gate: is the art on the line the art the packing order pinned? */
@Service
class PackagingMatchService {

    private final PackCheckService checks;
    private final PackCheckStore store;
    private final LotLookup lots;
    private final PackMatchPort packaging;
    private final BuiltInProfiles builtIn;
    private final CalculationTraceReader traces;
    private final JsonMapper json;
    private final Clock clock;
    private final PackagingMatchRule rule = new PackagingMatchRule();

    PackagingMatchService(PackCheckService checks, PackCheckStore store, LotLookup lots, PackMatchPort packaging, BuiltInProfiles builtIn,
                          CalculationTraceReader traces, JsonMapper json, Clock clock) {
        this.checks = checks;
        this.store = store;
        this.lots = lots;
        this.packaging = packaging;
        this.builtIn = builtIn;
        this.traces = traces;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    PackCheck run(UUID lotId, PackagingMatchRequest req, UUID by) {
        held(req.factoryId(), lotId);
        if (!packaging.required(lotId)) {
            throw new BusinessRuleException("PACKAGING_MATCH_NOT_REQUIRED", "This lot has no packaging art to match");
        }
        LotRef lot = checks.checkable(req.factoryId(), lotId);
        List<UUID> ids = Objects.requireNonNullElse(req.packagingLotIds(), List.of());
        List<String> nos = Objects.requireNonNullElse(req.packagingLotNos(), List.of());
        if (ids.isEmpty() && nos.isEmpty()) {
            throw new BusinessRuleException("PACKAGING_SCAN_REQUIRED", "Scan at least one roll on the line");
        }
        // Read before the facts: anything that lands in between makes this check out of date, never silently covered.
        long seen = packaging.lineState(lotId);
        PackMatchPort.Facts facts = packaging.facts(lotId, ids, nos);
        PackagingMatchInput input = new PackagingMatchInput(facts.expected().stream().map(PackagingMatchService::art).toList(),
                facts.loaded().stream()
                        .map(r -> new PackagingMatchInput.LoadedArt(r.lotNo(), r.art() == null ? null : art(r.art()), r.issued())).toList());
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        UUID profile = builtIn.ensure(req.factoryId(), rule.code(), today);
        PackCheck check = checks.record(req.factoryId(), lot, PackCheckService.PACKAGING_MATCH, rule, profile, input, req.deviceTime(), by);
        store.sawLine(check.id(), seen);
        return check;
    }

    @Transactional(readOnly = true)
    PackagingMatchView view(UUID factoryId, UUID lotId) {
        held(factoryId, lotId);
        if (!packaging.required(lotId)) return new PackagingMatchView(false, List.of(), List.of(), null);
        PackMatchPort.Facts facts = packaging.facts(lotId, List.of(), List.of());
        return new PackagingMatchView(true, facts.expected(), facts.loaded(), last(factoryId, lotId));
    }

    private void held(UUID factoryId, UUID lotId) {
        LotRef lot = lots.find(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        if (!lot.factoryIds().contains(factoryId)) throw new NotFoundException("Lot not found");
    }

    private PackagingMatchView.Last last(UUID factoryId, UUID lotId) {
        PackCheck check = store.forLot(lotId).stream()
                .filter(c -> c.factoryId().equals(factoryId) && c.checkType().equals(PackCheckService.PACKAGING_MATCH))
                .max(java.util.Comparator.comparing(PackCheck::createdAt)).orElse(null);
        if (check == null) return null;
        List<PackagingMatchView.Loaded> loaded = traces.forSubject(factoryId, "LOT", lotId, List.of(rule.code()), 100).stream()
                .filter(t -> t.id().equals(check.traceId())).findFirst()
                .map(t -> json.readValue(t.inputsJson(), Input.class).loaded()).orElse(List.of());
        boolean stale = store.outOfDate(check.id(), packaging.lineState(lotId));
        return new PackagingMatchView.Last(check.id(), check.createdAt(), check.flagCodes(), check.blocking(), stale, loaded);
    }

    private record Input(List<PackagingMatchView.Loaded> loaded, List<Object> expected) { }

    private static PackagingMatchInput.PackArt art(PackMatchPort.Art a) {
        return new PackagingMatchInput.PackArt(a.specId().toString(), a.specVersionId().toString(), a.versionNo(), a.brand(), a.flavorCode(),
                a.itemId().toString(), a.itemCode(), a.market(), a.plantCode());
    }
}
