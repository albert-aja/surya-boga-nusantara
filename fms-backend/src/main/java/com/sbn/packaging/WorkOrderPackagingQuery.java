package com.sbn.packaging;

import com.sbn.item.ItemQuery;
import com.sbn.platform.packaging.WorkOrderHeaderPort;
import com.sbn.platform.scope.ScopeGuard;
import com.sbn.platform.web.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What a work order prints: the choices before release, the pinned art after it. */
@Service
@Transactional(readOnly = true)
class WorkOrderPackagingQuery {

    private final JdbcTemplate jdbc;
    private final WorkOrderHeaderPort workOrders;
    private final WorkOrderPackagingService packaging;
    private final ItemQuery items;
    private final ScopeGuard scope;

    WorkOrderPackagingQuery(JdbcTemplate jdbc, WorkOrderHeaderPort workOrders, WorkOrderPackagingService packaging, ItemQuery items, ScopeGuard scope) {
        this.jdbc = jdbc;
        this.workOrders = workOrders;
        this.packaging = packaging;
        this.items = items;
        this.scope = scope;
    }

    WorkOrderPackaging get(UUID woId) {
        WorkOrderHeaderPort.Header header = workOrders.find(woId).filter(h -> scope.can("PACKAGING_VIEW", h.factoryId()))
                .orElseThrow(() -> new NotFoundException("Work order not found"));
        Pin pin = jdbc.query("""
                select p.spec_id, v.version_no, s.market, p.plant_factory_id, p.plant_code, v.status, v.sample, p.kind
                  from packaging.wo_spec_pin p join packaging.spec_version v on v.id = p.spec_version_id
                  join packaging.spec s on s.id = p.spec_id where p.wo_id = ?""",
                (rs, n) -> new Pin(rs.getObject("spec_id", UUID.class), rs.getInt("version_no"), rs.getString("market"),
                        rs.getObject("plant_factory_id", UUID.class), rs.getString("plant_code"), rs.getString("status"), rs.getBoolean("sample")),
                woId).stream().findFirst().orElse(null);
        String kind = items.find(header.itemId()).map(i -> WorkOrderPackagingService.kindOf(i.kind())).orElse(null);
        List<WorkOrderPackagingService.Candidate> candidates = kind == null ? List.of() : packaging.candidates(kind, header.itemId());
        if (pin == null && candidates.isEmpty()) return new WorkOrderPackaging(null, List.of(), null, null);
        List<String> markets = candidates.stream().filter(c -> c.versionId() != null).map(WorkOrderPackagingService.Candidate::market).toList();
        String problem = pin == null && markets.isEmpty() && "CONVERSION".equals(kind) ? "PACKAGING_SPEC_NOT_ACTIVE" : null;
        return new WorkOrderPackaging(kind, markets, pin, problem);
    }
}
