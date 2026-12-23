package com.sbn.trace;

import com.sbn.engine.profile.RuleParamCatalog;
import com.sbn.engine.trace.CalculationTraceReader;
import com.sbn.inventory.InventoryTraceQuery;
import com.sbn.inventory.InventoryTraceQuery.LotHeader;
import com.sbn.item.ItemInfo;
import com.sbn.item.ItemQuery;
import com.sbn.platform.compliance.LotComplianceLookup;
import com.sbn.platform.qc.LotQcLookup;
import com.sbn.platform.scope.ScopeGuard;
import com.sbn.platform.trace.LotLineagePort;
import com.sbn.platform.trace.ReceiptLineagePort;
import com.sbn.platform.web.NotFoundException;
import com.sbn.trace.LotChecks.CheckRow;
import com.sbn.trace.LotChecks.FlagView;
import com.sbn.trace.LotChecks.Subject;
import com.sbn.trace.LotDtos.Compliance;
import com.sbn.trace.LotDtos.Header;
import com.sbn.trace.LotDtos.Hold;
import com.sbn.trace.LotDtos.LotDetail;
import com.sbn.trace.LotDtos.ProducedBy;
import com.sbn.trace.LotDtos.StockRow;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The lot page read model. It gathers what inventory, compliance, QC, production lineage and the engine know about one lot,
 * through public queries and platform seams only, and keeps every factory-specific part to the caller's visible factories.
 */
@Service
@Transactional(readOnly = true)
class LotDetailService {

    static final String VIEW = "TRACE_VIEW";
    private static final int PER_SUBJECT = 100;
    private static final Set<String> BLOCKING_LOT_STATUS = Set.of("QUARANTINE", "REJECTED", "EXPIRED");

    private final InventoryTraceQuery inventory;
    private final ItemQuery items;
    private final LotComplianceLookup compliance;
    private final LotQcLookup qc;
    private final LotLineagePort lineage;
    private final ReceiptLineagePort receipts;
    private final CalculationTraceReader traces;
    private final ScopeGuard scope;
    private final JsonMapper json;

    LotDetailService(InventoryTraceQuery inventory, ItemQuery items, LotComplianceLookup compliance, LotQcLookup qc,
                     LotLineagePort lineage, ReceiptLineagePort receipts, CalculationTraceReader traces, ScopeGuard scope, JsonMapper json) {
        this.inventory = inventory;
        this.items = items;
        this.compliance = compliance;
        this.qc = qc;
        this.lineage = lineage;
        this.receipts = receipts;
        this.traces = traces;
        this.scope = scope;
        this.json = json;
    }

    LotDetail detail(UUID lotId) {
        LotHeader lot = inventory.findLotHeader(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        Set<UUID> visible = scope.current().factoryIds(VIEW);
        ItemInfo item = items.find(lot.itemId()).orElse(null);
        var itemCompliance = compliance.forItem(lot.itemId());

        List<StockRow> stock = inventory.findLotStockLocations(List.of(lotId), visible).stream()
                .map(s -> new StockRow(s.factoryId(), s.warehouseId(), s.binId(), s.qtyOnHand())).toList();
        List<ProducedBy> producedBy = producers(lotId, visible);
        var complianceHolds = compliance.holdsFor(lotId, visible);
        var inspections = qc.inspectionsFor(lotId, visible);
        var recalls = qc.openRecallFindingsFor(lotId, visible);

        List<Hold> holds = new ArrayList<>();
        for (var h : complianceHolds) {
            if ("OPEN".equals(h.status())) {
                String state = h.overrideRequested() ? "AWAITING_SECOND_APPROVAL" : h.status();
                holds.add(new Hold("COMPLIANCE", lotId, null, h.factoryId(), state, h.flagCodes(), true));
            }
        }
        if (BLOCKING_LOT_STATUS.contains(lot.status())) {
            holds.add(new Hold("LOT_STATUS", lotId, lot.lotNo(), null, lot.status(), List.of(), false));
        }
        for (var i : inspections) {
            if ("OPEN".equals(i.status()) || "FAILED".equals(i.status())) {
                holds.add(new Hold("INSPECTION", i.id(), i.no(), i.factoryId(), i.status(), List.of(), false));
            }
        }
        for (var r : recalls) holds.add(new Hold("RECALL", r.recallId(), r.recallNo(), r.factoryId(), r.status(), List.of(), false));

        Set<UUID> factories = new LinkedHashSet<>();
        stock.forEach(s -> factories.add(s.factoryId()));
        complianceHolds.forEach(h -> factories.add(h.factoryId()));
        inspections.forEach(i -> factories.add(i.factoryId()));
        recalls.forEach(r -> factories.add(r.factoryId()));
        producedBy.forEach(p -> factories.add(p.factoryId()));
        var receiptLines = receipts.receiptLinesOf(lotId, visible);
        receiptLines.forEach(r -> factories.add(r.factoryId()));
        List<CheckRow> all = checks(lotId, factories, producedBy, receiptLines, Integer.MAX_VALUE);

        return new LotDtos.LotDetail(
                new Header(lot.id(), lot.itemId(), item == null ? null : item.code(), item == null ? null : item.name(), lot.lotNo(),
                        lot.supplierLotNo(), lot.manufacturedAt(), lot.expiresAt(), lot.origin(), lot.status()),
                new Compliance(itemCompliance.halalRequired(), itemCompliance.qaReleaseRequired(), itemCompliance.bpomRegNo()),
                stock, producedBy, LotChecks.openFlags(all), holds);
    }

    List<CheckRow> checks(UUID lotId, int limit) {
        inventory.findLotHeader(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        Set<UUID> visible = scope.current().factoryIds(VIEW);
        List<ProducedBy> producedBy = producers(lotId, visible);
        Set<UUID> factories = new LinkedHashSet<>();
        inventory.findLotStockLocations(List.of(lotId), visible).forEach(s -> factories.add(s.factoryId()));
        compliance.holdsFor(lotId, visible).forEach(h -> factories.add(h.factoryId()));
        qc.inspectionsFor(lotId, visible).forEach(i -> factories.add(i.factoryId()));
        qc.openRecallFindingsFor(lotId, visible).forEach(r -> factories.add(r.factoryId()));
        producedBy.forEach(p -> factories.add(p.factoryId()));
        var receiptLines = receipts.receiptLinesOf(lotId, visible);
        receiptLines.forEach(r -> factories.add(r.factoryId()));
        return checks(lotId, factories, producedBy, receiptLines, Math.max(1, Math.min(100, limit)));
    }

    private List<ProducedBy> producers(UUID lotId, Set<UUID> visible) {
        Map<UUID, ProducedBy> byWo = new LinkedHashMap<>();
        for (var e : lineage.upstream(List.of(lotId), visible)) byWo.putIfAbsent(e.woId(), new ProducedBy(e.woId(), e.woNo(), e.factoryId()));
        return List.copyOf(byWo.values());
    }

    /** Runs on the lot, on its receipt lines and on the work orders that made it: one hop, not the whole graph. */
    private List<CheckRow> checks(UUID lotId, Set<UUID> lotFactories, List<ProducedBy> producedBy,
                                  List<ReceiptLineagePort.ReceiptLine> receiptLines, int limit) {
        List<Subject> subjects = new ArrayList<>();
        for (UUID f : lotFactories) subjects.add(new Subject("LOT", lotId, f));
        for (ReceiptLineagePort.ReceiptLine line : receiptLines) subjects.add(new Subject("RECEIPT_LINE", line.lineId(), line.factoryId()));
        for (ProducedBy p : producedBy) {
            subjects.add(new Subject("WORK_ORDER", p.woId(), p.factoryId()));
            subjects.add(new Subject("WO_OPERATION", p.woId(), p.factoryId()));
        }
        Set<String> rules = RuleParamCatalog.ruleCodes();
        List<List<CheckRow>> perSubject = new ArrayList<>();
        for (Subject s : subjects) {
            perSubject.add(traces.forSubject(s.factoryId(), s.type(), s.id(), rules, PER_SUBJECT).stream().map(this::row).toList());
        }
        return LotChecks.merge(perSubject, limit);
    }

    @SuppressWarnings("unchecked")
    private CheckRow row(CalculationTraceReader.TraceView v) {
        List<Map<String, Object>> flagMaps = json.readValue(v.flagsJson(), List.class);
        List<FlagView> flags = flagMaps.stream().map(f -> new FlagView(String.valueOf(f.get("code")), String.valueOf(f.get("severity")))).toList();
        return new CheckRow(v.id(), v.ruleCode(), v.subjectType(), v.subjectId(), v.profileVersion(), v.deviceTime(), v.serverReceivedAt(),
                json.readValue(v.inputsJson(), Object.class), json.readValue(v.metricsJson(), Object.class), flags);
    }
}
