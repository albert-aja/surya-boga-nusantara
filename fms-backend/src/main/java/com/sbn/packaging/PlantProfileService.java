package com.sbn.packaging;

import static com.sbn.packaging.PackagingSupport.blankToNull;
import static com.sbn.packaging.PackagingSupport.currentStaff;
import static com.sbn.packaging.PackagingSupport.requireCreator;
import static com.sbn.packaging.PackagingSupport.requireStatus;

import com.sbn.approval.ApprovalService;
import com.sbn.approval.ApprovalSubmitCommand;
import com.sbn.platform.audit.AuditService;
import com.sbn.platform.scope.FactoryDirectory;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Plant print profiles: the company, address and Halal certificate printed for the plant that makes a lot. One profile per factory
 * is ACTIVE at a time and a plant code is ACTIVE in one factory only. Versions are approved like specs.
 */
@Service
@Transactional
class PlantProfileService {

    static final String DOC_TYPE = "PLANT_PRINT_PROFILE";
    private static final String MANAGE = "PACKAGING_MANAGE", APPROVE = "PACKAGING_APPROVE", VIEW = "PACKAGING_VIEW";
    private static final Pattern CODE = Pattern.compile("^[A-Z]{2,8}$");

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final FactoryDirectory factories;
    private final ScopeGuard scope;
    private final AuditService audit;
    private final Clock clock;
    private final ApprovalService approvals;

    PlantProfileService(JdbcTemplate jdbc, JsonMapper json, FactoryDirectory factories, ScopeGuard scope, AuditService audit, Clock clock,
                        ApprovalService approvals) {
        this.jdbc = jdbc;
        this.json = json;
        this.factories = factories;
        this.scope = scope;
        this.audit = audit;
        this.clock = clock;
        this.approvals = approvals;
    }

    // ------------------------------------------------------------ queries
    @Transactional(readOnly = true)
    List<PlantProfile> list(UUID factoryId) {
        if (factoryId != null) {
            if (!scope.can(VIEW, factoryId)) throw new NotFoundException("Factory not found");
            return jdbc.query("select * from packaging.plant_profile where factory_id = ? order by version_no", (rs, n) -> map(rs), factoryId);
        }
        Set<UUID> visible = scope.current().factoryIds(VIEW);
        if (visible.isEmpty()) return List.of();
        String marks = String.join(", ", visible.stream().map(v -> "?").toList());
        return jdbc.query("select * from packaging.plant_profile where factory_id in (" + marks + ") order by factory_id, version_no",
                (rs, n) -> map(rs), visible.toArray());
    }

    /** The factory's ACTIVE profile, if it has one. */
    @Transactional(readOnly = true)
    java.util.Optional<PlantProfile> activeFor(UUID factoryId) {
        return jdbc.query("select * from packaging.plant_profile where factory_id = ? and status = 'ACTIVE'", (rs, n) -> map(rs), factoryId).stream().findFirst();
    }

    @Transactional(readOnly = true)
    PlantProfile get(UUID id) {
        PlantProfile p = load(id, false);
        if (!scope.can(VIEW, p.factoryId())) throw new NotFoundException("Plant print profile not found");
        return p;
    }

    // ------------------------------------------------------------ commands
    PlantProfile create(PlantProfileRequest req) {
        requireOrgWide(MANAGE);
        String code = checkedCode(req.plantCode());
        requireFactory(req.factoryId());
        lockFactory(req.factoryId());
        Integer open = jdbc.queryForObject("select count(*) from packaging.plant_profile where factory_id = ? and status in ('DRAFT', 'IN_REVIEW')", Integer.class, req.factoryId());
        if (open != null && open > 0) throw new ConflictException("This factory already has a draft or a profile in review");
        Integer next = jdbc.queryForObject("select coalesce(max(version_no), 0) + 1 from packaging.plant_profile where factory_id = ?", Integer.class, req.factoryId());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into packaging.plant_profile(id, factory_id, plant_code, version_no, status, sample, company_name, address_lines,
                                                    halal_cert_id, shared_line_allergens, effective_from, created_by)
                values (?, ?, ?, ?, 'DRAFT', ?, ?, ?::jsonb, ?, ?::jsonb, ?, ?)""",
                id, req.factoryId(), code, next, Boolean.TRUE.equals(req.sample()), req.companyName().trim(),
                json.writeValueAsString(lines(req)), blankToNull(req.halalCertId()), json.writeValueAsString(req.sharedLineAllergens()),
                req.effectiveFrom(), currentStaff());
        PlantProfile res = load(id, false);
        audit.record("PLANT_PROFILE_CREATED", "plant_profile", id, res.factoryId(), null, res);
        return res;
    }

    PlantProfile update(UUID id, PlantProfileRequest req) {
        requireOrgWide(MANAGE);
        PlantProfile p = load(id, true);
        requireCreator(p.createdBy());
        requireStatus(p.status(), "DRAFT", "Only a draft can be edited");
        if (!p.factoryId().equals(req.factoryId())) throw new BusinessRuleException("SPEC_CONTENT_INVALID", "The factory of a profile cannot be changed");
        String code = checkedCode(req.plantCode());
        jdbc.update("""
                update packaging.plant_profile set plant_code = ?, sample = ?, company_name = ?, address_lines = ?::jsonb, halal_cert_id = ?,
                       shared_line_allergens = ?::jsonb, effective_from = ?, updated_at = now(), version = version + 1
                 where id = ?""", code, Boolean.TRUE.equals(req.sample()), req.companyName().trim(), json.writeValueAsString(lines(req)),
                blankToNull(req.halalCertId()), json.writeValueAsString(req.sharedLineAllergens()), req.effectiveFrom(), id);
        PlantProfile res = load(id, false);
        audit.record("PLANT_PROFILE_UPDATED", "plant_profile", id, res.factoryId(), p, res);
        return res;
    }

    PlantProfile submit(UUID id) {
        requireOrgWide(MANAGE);
        PlantProfile p = load(id, true);
        requireCreator(p.createdBy());
        requireStatus(p.status(), "DRAFT", "Only a draft can be submitted");
        List<String> missing = new ArrayList<>();
        if (p.companyName().isBlank()) missing.add("company_name");
        if (p.addressLines().isEmpty()) missing.add("address_lines");
        if (p.sharedLineAllergens().id() == null || p.sharedLineAllergens().id().isBlank()) missing.add("shared_line_allergens.id");
        if (p.sharedLineAllergens().en() == null || p.sharedLineAllergens().en().isBlank()) missing.add("shared_line_allergens.en");
        if (!missing.isEmpty()) throw new BusinessRuleException("SPEC_INCOMPLETE", "Plant print profile is incomplete: " + String.join(", ", missing));
        UUID me = currentStaff();
        jdbc.update("update packaging.plant_profile set status = 'IN_REVIEW', submitted_by = ?, decision_note = null, decided_at = null, updated_at = now(), version = version + 1 where id = ?",
                me, id);
        approvals.submit(new ApprovalSubmitCommand(DOC_TYPE, id, p.plantCode() + " v" + p.versionNo(), p.factoryId(), null, me,
                Map.of("plant_code", p.plantCode()), null));
        PlantProfile res = load(id, false);
        audit.record("PLANT_PROFILE_SUBMITTED", "plant_profile", id, res.factoryId(), null, res);
        return res;
    }

    PlantProfile approve(UUID id, String note) {
        requireOrgWide(APPROVE);
        PlantProfile p = load(id, true);
        requireStatus(p.status(), "IN_REVIEW", "Only a profile in review can be approved");
        approvals.approveByDocument(DOC_TYPE, id, note, "WEB", null);
        return load(id, false);
    }

    PlantProfile reject(UUID id, String note) {
        requireOrgWide(APPROVE);
        if (note == null || note.isBlank()) throw new BusinessRuleException("REJECTION_REASON_REQUIRED", "A reason is required to reject a profile");
        PlantProfile p = load(id, true);
        requireStatus(p.status(), "IN_REVIEW", "Only a profile in review can be rejected");
        approvals.rejectByDocument(DOC_TYPE, id, note.trim(), "WEB", null);
        return load(id, false);
    }

    PlantProfile retire(UUID id, String note) {
        requireOrgWide(APPROVE);
        PlantProfile p = load(id, true);
        requireStatus(p.status(), "ACTIVE", "Only the active profile can be retired");
        jdbc.update("update packaging.plant_profile set status = 'RETIRED', decision_note = ?, decided_at = ?, updated_at = now(), version = version + 1 where id = ?",
                blankToNull(note), Timestamp.from(Instant.now(clock)), id);
        PlantProfile res = load(id, false);
        audit.record("PLANT_PROFILE_RETIRED", "plant_profile", id, res.factoryId(), null, res);
        return res;
    }

    // ------------------------------------------------------------ approval outcomes
    void completeApproval(UUID id, UUID decidedBy, String note) {
        PlantProfile p = load(id, true);
        lockFactory(p.factoryId());
        requireStatus(p.status(), "IN_REVIEW", "Only a profile in review can be approved");
        Integer taken = jdbc.queryForObject("select count(*) from packaging.plant_profile where plant_code = ? and status = 'ACTIVE' and factory_id <> ?",
                Integer.class, p.plantCode(), p.factoryId());
        if (taken != null && taken > 0) {
            throw new ConflictException("PLANT_CODE_IN_USE", "Plant code " + p.plantCode() + " is already the active code of another factory");
        }
        jdbc.update("update packaging.plant_profile set status = 'SUPERSEDED', updated_at = now(), version = version + 1 where factory_id = ? and status = 'ACTIVE'", p.factoryId());
        jdbc.update("update packaging.plant_profile set status = 'ACTIVE', approved_by = ?, decided_at = ?, decision_note = ?, updated_at = now(), version = version + 1 where id = ?",
                decidedBy, Timestamp.from(Instant.now(clock)), blankToNull(note), id);
        audit.record("PLANT_PROFILE_APPROVED", "plant_profile", id, p.factoryId(), null, load(id, false));
    }

    void completeRejection(UUID id, UUID decidedBy, String reason) {
        PlantProfile p = load(id, true);
        requireStatus(p.status(), "IN_REVIEW", "Only a profile in review can be rejected");
        jdbc.update("update packaging.plant_profile set status = 'DRAFT', decision_note = ?, decided_at = ?, approved_by = ?, updated_at = now(), version = version + 1 where id = ?",
                reason == null ? null : reason.trim(), Timestamp.from(Instant.now(clock)), decidedBy, id);
        audit.record("PLANT_PROFILE_REJECTED", "plant_profile", id, p.factoryId(), null, load(id, false));
    }

    void completeCancellation(UUID id, UUID actorId) {
        PlantProfile p = load(id, true);
        if (!"IN_REVIEW".equals(p.status())) return;
        jdbc.update("update packaging.plant_profile set status = 'DRAFT', updated_at = now(), version = version + 1 where id = ?", id);
    }

    // ------------------------------------------------------------ helpers
    private static String checkedCode(String raw) {
        String code = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!CODE.matcher(code).matches()) throw new BusinessRuleException("SPEC_CONTENT_INVALID", "plantCode must be 2 to 8 capital letters");
        return code;
    }

    private static List<String> lines(PlantProfileRequest req) {
        return req.addressLines().stream().map(String::trim).filter(l -> !l.isEmpty()).toList();
    }

    private void requireFactory(UUID factoryId) {
        if (factories.find(factoryId).isEmpty()) throw new NotFoundException("Factory not found");
    }

    /** Serialises changes of one factory's profiles. */
    private void lockFactory(UUID factoryId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, "plant-profile:" + factoryId);
    }

    private PlantProfile load(UUID id, boolean lock) {
        try {
            return jdbc.queryForObject("select * from packaging.plant_profile where id = ?" + (lock ? " for update" : ""), (rs, n) -> map(rs), id);
        } catch (EmptyResultDataAccessException e) {
            throw new NotFoundException("Plant print profile not found");
        }
    }

    private PlantProfile map(ResultSet rs) throws SQLException {
        Timestamp decided = rs.getTimestamp("decided_at");
        List<String> lines = new ArrayList<>();
        json.readTree(rs.getString("address_lines")).forEach(n -> lines.add(n.asString("")));
        JsonNode allergens = json.readTree(rs.getString("shared_line_allergens"));
        return new PlantProfile(rs.getObject("id", UUID.class), rs.getObject("factory_id", UUID.class), rs.getString("plant_code"), rs.getInt("version_no"),
                rs.getString("status"), rs.getBoolean("sample"), rs.getString("company_name"), lines, rs.getString("halal_cert_id"),
                new LocalizedText(allergens.path("id").asString(""), allergens.path("en").asString("")), rs.getDate("effective_from").toLocalDate(),
                rs.getObject("created_by", UUID.class), rs.getObject("submitted_by", UUID.class), rs.getObject("approved_by", UUID.class),
                decided == null ? null : decided.toInstant(), rs.getString("decision_note"));
    }

    private void requireOrgWide(String permission) {
        if (!scope.orgWide(permission)) throw new AccessDeniedException("Organization-wide " + permission + " required");
    }
}
