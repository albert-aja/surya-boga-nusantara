package com.sbn.packaging;

import static com.sbn.packaging.PackagingSupport.blankToNull;
import static com.sbn.packaging.PackagingSupport.currentStaff;

import com.sbn.approval.ApprovalService;
import com.sbn.approval.ApprovalSubmitCommand;
import com.sbn.item.ItemInfo;
import com.sbn.item.ItemQuery;
import com.sbn.platform.audit.AuditService;
import com.sbn.platform.compliance.LotComplianceLookup;
import com.sbn.platform.scope.ScopeGuard;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.ConflictException;
import com.sbn.platform.web.NotFoundException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Packaging specs, one per finished SKU and market. Versions go DRAFT → IN_REVIEW → ACTIVE → SUPERSEDED/RETIRED, as BOM versions do.
 * Only the author edits, submits or discards a draft, and the approver can never be the submitter (the approval policy enforces it).
 */
@Service
@Transactional
class SpecService {

    static final String DOC_TYPE = "PACKAGING_SPEC";
    private static final String MANAGE = "PACKAGING_MANAGE", APPROVE = "PACKAGING_APPROVE";

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final ItemQuery items;
    private final LotComplianceLookup compliance;
    private final ScopeGuard scope;
    private final AuditService audit;
    private final Clock clock;
    private final ApprovalService approvals;

    SpecService(JdbcTemplate jdbc, JsonMapper json, ItemQuery items, LotComplianceLookup compliance, ScopeGuard scope,
                AuditService audit, Clock clock, ApprovalService approvals) {
        this.jdbc = jdbc;
        this.json = json;
        this.items = items;
        this.compliance = compliance;
        this.scope = scope;
        this.audit = audit;
        this.clock = clock;
        this.approvals = approvals;
    }

    record VersionRow(UUID id, UUID specId, int no, String status, boolean sample, java.time.LocalDate effectiveFrom, UUID createdBy,
                      UUID submittedBy, UUID approvedBy, Instant decidedAt, String decisionNote, JsonNode content) { }

    // ------------------------------------------------------------ queries
    @Transactional(readOnly = true)
    List<SpecSummary> list(UUID itemId, String brand, String flavorCode, String market) {
        return summaries(itemId, brand, flavorCode, market, null);
    }

    @Transactional(readOnly = true)
    SpecDetail get(UUID id) {
        List<SpecSummary> found = summaries(null, null, null, null, id);
        if (found.isEmpty()) throw new NotFoundException("Packaging spec not found");
        List<VersionSummary> versions = jdbc.query("select * from packaging.spec_version where spec_id = ? order by version_no", (rs, n) -> {
            VersionRow v = mapVersion(rs);
            return new VersionSummary(v.no(), v.status(), v.sample(), v.effectiveFrom(), v.createdBy(), v.submittedBy(), v.approvedBy(), v.decidedAt(), v.decisionNote());
        }, id);
        return new SpecDetail(found.get(0), versions);
    }

    @Transactional(readOnly = true)
    VersionDetail version(UUID specId, int no) {
        return toDetail(loadVersion(specId, no, false));
    }

    private List<SpecSummary> summaries(UUID itemId, String brand, String flavorCode, String market, UUID specId) {
        StringBuilder sql = new StringBuilder("""
                select s.id, s.item_id, s.packaging_item_id, s.market, cv.version_no as current_no, cv.status as current_status, cv.sample as current_sample,
                       lv.version_no as latest_no, lv.status as latest_status, lv.sample as latest_sample, lv.content as latest_content
                  from packaging.spec s
                  left join packaging.spec_version cv on cv.id = s.current_version_id
                  join lateral (select * from packaging.spec_version v where v.spec_id = s.id order by v.version_no desc limit 1) lv on true
                 where true""");
        List<Object> args = new ArrayList<>();
        if (specId != null) { sql.append(" and s.id = ?"); args.add(specId); }
        if (itemId != null) { sql.append(" and s.item_id = ?"); args.add(itemId); }
        if (market != null && !market.isBlank()) { sql.append(" and s.market = ?"); args.add(market); }
        if (brand != null && !brand.isBlank()) { sql.append(" and lv.content ->> 'brand' = ?"); args.add(brand); }
        if (flavorCode != null && !flavorCode.isBlank()) { sql.append(" and lv.content ->> 'flavor_code' = ?"); args.add(flavorCode); }
        sql.append(" order by s.market, s.id");
        Map<UUID, ItemInfo> known = new HashMap<>();
        return jdbc.query(sql.toString(), (rs, n) -> {
            UUID item = rs.getObject("item_id", UUID.class);
            ItemInfo info = known.computeIfAbsent(item, i -> items.find(i).orElse(null));
            JsonNode content = json.readTree(rs.getString("latest_content"));
            Integer currentNo = (Integer) rs.getObject("current_no");
            return new SpecSummary(rs.getObject("id", UUID.class), item, info == null ? null : info.code(), info == null ? null : info.name(),
                    rs.getString("market"), content.path("brand").asString(null), content.path("flavor_code").asString(null),
                    content.path("3_pack_size").path("size_code").asString(null), rs.getObject("packaging_item_id", UUID.class), currentNo,
                    rs.getString("current_status"), rs.getInt("latest_no"), rs.getString("latest_status"), rs.getBoolean("latest_sample"), rs.getBoolean("current_sample"));
        }, args.toArray());
    }

    // ------------------------------------------------------------ commands
    SpecDetail create(CreateSpecRequest req) {
        requireOrgWide(MANAGE);
        ItemInfo item = items.find(req.itemId()).orElseThrow(() -> new BusinessRuleException("SPEC_ITEM_INVALID", "Item not found"));
        if (!"FINISHED_GOOD".equals(item.kind())) throw new BusinessRuleException("SPEC_ITEM_INVALID", "A spec belongs to a finished good, not " + item.kind());
        if (req.packagingItemId() != null) checkPackagingItem(req.packagingItemId(), req.itemId());
        SpecContentValidator.validateShape(req.market(), req.content());
        Integer existing = jdbc.queryForObject("select count(*) from packaging.spec where item_id = ? and market = ?", Integer.class, req.itemId(), req.market());
        if (existing != null && existing > 0) throw new ConflictException("A packaging spec already exists for this item and market");
        UUID specId = UUID.randomUUID(), versionId = UUID.randomUUID();
        UUID me = currentStaff();
        jdbc.update("insert into packaging.spec(id, item_id, packaging_item_id, market, created_by) values (?, ?, ?, ?, ?)",
                specId, req.itemId(), req.packagingItemId(), req.market(), me);
        insertVersion(versionId, specId, 1, req.effectiveFrom(), Boolean.TRUE.equals(req.sample()), req.content(), me);
        SpecDetail res = get(specId);
        audit.record("PACKAGING_SPEC_CREATED", "packaging_spec", specId, null, null, res.summary());
        return res;
    }

    VersionDetail newVersion(UUID specId, VersionRequest req) {
        requireOrgWide(MANAGE);
        String market = lockSpec(specId);
        SpecContentValidator.validateShape(market, req.content());
        Integer open = jdbc.queryForObject("select count(*) from packaging.spec_version where spec_id = ? and status in ('DRAFT', 'IN_REVIEW')", Integer.class, specId);
        if (open != null && open > 0) throw new ConflictException("This spec already has a draft or a version in review");
        Integer next = jdbc.queryForObject("select coalesce(max(version_no), 0) + 1 from packaging.spec_version where spec_id = ?", Integer.class, specId);
        UUID versionId = UUID.randomUUID();
        insertVersion(versionId, specId, next, req.effectiveFrom(), Boolean.TRUE.equals(req.sample()), req.content(), currentStaff());
        VersionDetail res = toDetail(loadVersion(specId, next, false));
        audit.record("PACKAGING_SPEC_VERSION_CREATED", "packaging_spec_version", versionId, null, null, summary(res));
        return res;
    }

    VersionDetail update(UUID specId, int no, VersionRequest req) {
        requireOrgWide(MANAGE);
        String market = lockSpec(specId);
        VersionRow v = loadVersion(specId, no, true);
        requireCreator(v);
        requireStatus(v, "DRAFT", "Only a draft can be edited");
        SpecContentValidator.validateShape(market, req.content());
        jdbc.update("""
                update packaging.spec_version set content = ?::jsonb, effective_from = ?, sample = ?, updated_at = now(), version = version + 1
                 where id = ?""", json.writeValueAsString(req.content()), req.effectiveFrom(), Boolean.TRUE.equals(req.sample()), v.id());
        VersionDetail res = toDetail(loadVersion(specId, no, false));
        audit.record("PACKAGING_SPEC_VERSION_UPDATED", "packaging_spec_version", v.id(), null, summary(toDetail(v)), summary(res));
        return res;
    }

    void discard(UUID specId, int no) {
        requireOrgWide(MANAGE);
        lockSpec(specId);
        VersionRow v = loadVersion(specId, no, true);
        requireCreator(v);
        requireStatus(v, "DRAFT", "Only a draft can be discarded");
        jdbc.update("delete from packaging.spec_version where id = ?", v.id());
        Integer left = jdbc.queryForObject("select count(*) from packaging.spec_version where spec_id = ?", Integer.class, specId);
        if (left != null && left == 0) jdbc.update("delete from packaging.spec where id = ?", specId);
        audit.record("PACKAGING_SPEC_VERSION_DISCARDED", "packaging_spec_version", v.id(), null, summary(toDetail(v)), null);
    }

    VersionDetail submit(UUID specId, int no) {
        requireOrgWide(MANAGE);
        String market = lockSpec(specId);
        VersionRow v = loadVersion(specId, no, true);
        requireCreator(v);
        requireStatus(v, "DRAFT", "Only a draft can be submitted");
        SpecContentValidator.validateShape(market, v.content());
        UUID itemId = jdbc.queryForObject("select item_id from packaging.spec where id = ?", UUID.class, specId);
        ItemInfo item = items.find(itemId).orElseThrow(() -> new BusinessRuleException("SPEC_ITEM_INVALID", "Item not found"));
        List<String> missing = new ArrayList<>(SpecContentValidator.missingForSubmit(market, v.content()));
        if (!Ean13.isValid(item.gtin())) missing.add("gtin");
        if (SpecContentValidator.isDomestic(market) && compliance.forItem(itemId).bpomRegNo() == null) missing.add("bpom_md");
        if (!missing.isEmpty()) throw new BusinessRuleException("SPEC_INCOMPLETE", "Spec is incomplete: " + String.join(", ", missing));
        UUID me = currentStaff();
        jdbc.update("update packaging.spec_version set status = 'IN_REVIEW', submitted_by = ?, decision_note = null, decided_at = null, updated_at = now(), version = version + 1 where id = ?",
                me, v.id());
        approvals.submit(new ApprovalSubmitCommand(DOC_TYPE, v.id(), item.code() + " " + market + " v" + no, null, null, me, Map.of("market", market), null));
        VersionDetail res = toDetail(loadVersion(specId, no, false));
        audit.record("PACKAGING_SPEC_VERSION_SUBMITTED", "packaging_spec_version", v.id(), null, null, summary(res));
        return res;
    }

    VersionDetail approve(UUID specId, int no, String note) {
        requireOrgWide(APPROVE);
        lockSpec(specId);
        VersionRow v = loadVersion(specId, no, true);
        requireStatus(v, "IN_REVIEW", "Only a version in review can be approved");
        approvals.approveByDocument(DOC_TYPE, v.id(), note, "WEB", null);
        return toDetail(loadVersion(specId, no, false));
    }

    VersionDetail reject(UUID specId, int no, String note) {
        requireOrgWide(APPROVE);
        if (note == null || note.isBlank()) throw new BusinessRuleException("REJECTION_REASON_REQUIRED", "A reason is required to reject a version");
        lockSpec(specId);
        VersionRow v = loadVersion(specId, no, true);
        requireStatus(v, "IN_REVIEW", "Only a version in review can be rejected");
        approvals.rejectByDocument(DOC_TYPE, v.id(), note.trim(), "WEB", null);
        return toDetail(loadVersion(specId, no, false));
    }

    VersionDetail retire(UUID specId, int no, String note) {
        requireOrgWide(APPROVE);
        lockSpec(specId);
        VersionRow v = loadVersion(specId, no, true);
        requireStatus(v, "ACTIVE", "Only the active version can be retired");
        jdbc.update("update packaging.spec set current_version_id = null, updated_at = now(), version = version + 1 where id = ?", specId);
        jdbc.update("update packaging.spec_version set status = 'RETIRED', decision_note = ?, decided_at = ?, updated_at = now(), version = version + 1 where id = ?",
                blankToNull(note), Timestamp.from(Instant.now(clock)), v.id());
        VersionDetail res = toDetail(loadVersion(specId, no, false));
        audit.record("PACKAGING_SPEC_VERSION_RETIRED", "packaging_spec_version", v.id(), null, null, summary(res));
        return res;
    }

    // ------------------------------------------------------------ approval outcomes
    void completeApproval(UUID versionId, UUID decidedBy, String note) {
        VersionRow v = loadVersionById(versionId);
        lockSpec(v.specId());
        requireStatus(v, "IN_REVIEW", "Only a version in review can be approved");
        jdbc.update("update packaging.spec_version set status = 'SUPERSEDED', updated_at = now(), version = version + 1 where spec_id = ? and status = 'ACTIVE'", v.specId());
        jdbc.update("""
                update packaging.spec_version set status = 'ACTIVE', approved_by = ?, decided_at = ?, decision_note = ?, updated_at = now(), version = version + 1
                 where id = ?""", decidedBy, Timestamp.from(Instant.now(clock)), blankToNull(note), v.id());
        jdbc.update("update packaging.spec set current_version_id = ?, updated_at = now(), version = version + 1 where id = ?", v.id(), v.specId());
        audit.record("PACKAGING_SPEC_VERSION_APPROVED", "packaging_spec_version", v.id(), null, null, summary(toDetail(loadVersionById(versionId))));
    }

    void completeRejection(UUID versionId, UUID decidedBy, String reason) {
        VersionRow v = loadVersionById(versionId);
        requireStatus(v, "IN_REVIEW", "Only a version in review can be rejected");
        jdbc.update("update packaging.spec_version set status = 'DRAFT', decision_note = ?, decided_at = ?, approved_by = ?, updated_at = now(), version = version + 1 where id = ?",
                reason == null ? null : reason.trim(), Timestamp.from(Instant.now(clock)), decidedBy, v.id());
        audit.record("PACKAGING_SPEC_VERSION_REJECTED", "packaging_spec_version", v.id(), null, null, summary(toDetail(loadVersionById(versionId))));
    }

    void completeCancellation(UUID versionId, UUID actorId) {
        VersionRow v = loadVersionById(versionId);
        if (!"IN_REVIEW".equals(v.status())) return;
        jdbc.update("update packaging.spec_version set status = 'DRAFT', updated_at = now(), version = version + 1 where id = ?", v.id());
    }

    // ------------------------------------------------------------ helpers
    private void insertVersion(UUID id, UUID specId, int no, java.time.LocalDate effectiveFrom, boolean sample, JsonNode content, UUID me) {
        jdbc.update("""
                insert into packaging.spec_version(id, spec_id, version_no, status, sample, content, effective_from, created_by)
                values (?, ?, ?, 'DRAFT', ?, ?::jsonb, ?, ?)""", id, specId, no, sample, json.writeValueAsString(content), effectiveFrom, me);
    }

    /** Locks the spec row and returns its market. */
    /** Sets or clears the PACKAGING item that carries this spec's art. */
    SpecDetail setPackagingItem(UUID specId, UUID packagingItemId) {
        requireOrgWide(MANAGE);
        lockSpec(specId);
        SpecSummary before = get(specId).summary();
        if (packagingItemId != null) checkPackagingItem(packagingItemId, before.itemId());
        jdbc.update("update packaging.spec set packaging_item_id = ?, updated_at = now(), version = version + 1 where id = ?", packagingItemId, specId);
        SpecDetail res = get(specId);
        audit.record("PACKAGING_SPEC_ITEM_SET", "packaging_spec", specId, null, before, res.summary());
        return res;
    }

    /** One packaging item carries one product's art (its markets), never two products'. */
    private void checkPackagingItem(UUID packagingItemId, UUID itemId) {
        ItemInfo packaging = items.find(packagingItemId)
                .orElseThrow(() -> new BusinessRuleException("PACKAGING_ITEM_INVALID", "Packaging item not found"));
        if (!"PACKAGING".equals(packaging.kind())) throw new BusinessRuleException("PACKAGING_ITEM_INVALID", "The printed packaging item must have kind PACKAGING");
        jdbc.query("select pg_advisory_xact_lock(hashtext(?))", rs -> null, "packaging-item:" + packagingItemId);
        Integer others = jdbc.queryForObject("select count(*) from packaging.spec where packaging_item_id = ? and item_id <> ?", Integer.class,
                packagingItemId, itemId);
        if (others != null && others > 0) {
            throw new BusinessRuleException("PACKAGING_ITEM_TAKEN", "This packaging item already carries the art of another product");
        }
    }

    private String lockSpec(UUID specId) {
        try {
            return jdbc.queryForObject("select market from packaging.spec where id = ? for update", String.class, specId);
        } catch (EmptyResultDataAccessException e) {
            throw new NotFoundException("Packaging spec not found");
        }
    }

    private VersionRow loadVersion(UUID specId, int no, boolean lock) {
        try {
            return jdbc.queryForObject("select * from packaging.spec_version where spec_id = ? and version_no = ?" + (lock ? " for update" : ""),
                    (rs, n) -> mapVersion(rs), specId, no);
        } catch (EmptyResultDataAccessException e) {
            throw new NotFoundException("Packaging spec version not found");
        }
    }

    private VersionRow loadVersionById(UUID id) {
        try {
            return jdbc.queryForObject("select * from packaging.spec_version where id = ?", (rs, n) -> mapVersion(rs), id);
        } catch (EmptyResultDataAccessException e) {
            throw new NotFoundException("Packaging spec version not found");
        }
    }

    private VersionRow mapVersion(ResultSet rs) throws SQLException {
        Timestamp decided = rs.getTimestamp("decided_at");
        return new VersionRow(rs.getObject("id", UUID.class), rs.getObject("spec_id", UUID.class), rs.getInt("version_no"), rs.getString("status"),
                rs.getBoolean("sample"), rs.getDate("effective_from").toLocalDate(), rs.getObject("created_by", UUID.class),
                rs.getObject("submitted_by", UUID.class), rs.getObject("approved_by", UUID.class), decided == null ? null : decided.toInstant(),
                rs.getString("decision_note"), json.readTree(rs.getString("content")));
    }

    private static VersionDetail toDetail(VersionRow v) {
        return new VersionDetail(v.id(), v.specId(), v.no(), v.status(), v.sample(), v.effectiveFrom(), v.createdBy(), v.submittedBy(),
                v.approvedBy(), v.decidedAt(), v.decisionNote(), v.content());
    }

    /** What goes into the audit log: the version without its (large) content. */
    private static VersionSummary summary(VersionDetail v) {
        return new VersionSummary(v.versionNo(), v.status(), v.sample(), v.effectiveFrom(), v.createdBy(), v.submittedBy(), v.approvedBy(), v.decidedAt(), v.decisionNote());
    }

    private void requireOrgWide(String permission) {
        if (!scope.orgWide(permission)) throw new AccessDeniedException("Organization-wide " + permission + " required");
    }

    private void requireCreator(VersionRow v) {
        PackagingSupport.requireCreator(v.createdBy());
    }

    private static void requireStatus(VersionRow v, String expected, String message) {
        PackagingSupport.requireStatus(v.status(), expected, message);
    }
}
