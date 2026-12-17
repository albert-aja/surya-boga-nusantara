package com.pms.compliance;

import java.sql.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class JdbcComplianceStore implements ComplianceStore {

    private static final String COLS = "id, supplier_id, item_id, cert_no, issuer, valid_from, valid_to, status";
    private static final RowMapper<HalalCertificate> MAP = (rs, n) -> new HalalCertificate(
            rs.getObject("id", UUID.class), rs.getObject("supplier_id", UUID.class), rs.getObject("item_id", UUID.class),
            rs.getString("cert_no"), rs.getString("issuer"), rs.getDate("valid_from").toLocalDate(),
            rs.getDate("valid_to").toLocalDate(), rs.getString("status"));

    private final JdbcTemplate jdbc;

    JdbcComplianceStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insertCert(HalalCertificate c) {
        jdbc.update("insert into compliance.halal_certificate(id, supplier_id, item_id, cert_no, issuer, valid_from, valid_to, status) "
                        + "values (?, ?, ?, ?, ?, ?, ?, ?)",
                c.id(), c.supplierId(), c.itemId(), c.certNo(), c.issuer(), Date.valueOf(c.validFrom()), Date.valueOf(c.validTo()), c.status());
    }

    @Override
    public Optional<HalalCertificate> findCert(UUID id) {
        return jdbc.query("select " + COLS + " from compliance.halal_certificate where id = ?", MAP, id).stream().findFirst();
    }

    @Override
    public boolean certExists(UUID supplierId, String certNo) {
        Integer n = jdbc.queryForObject("select count(*) from compliance.halal_certificate where supplier_id = ? and upper(cert_no) = upper(?)",
                Integer.class, supplierId, certNo);
        return n != null && n > 0;
    }

    @Override
    public void setCertStatus(UUID id, String status) {
        jdbc.update("update compliance.halal_certificate set status = ? where id = ?", status, id);
    }

    @Override
    public List<HalalCertificate> listCerts(UUID supplierId) {
        return jdbc.query("select " + COLS + " from compliance.halal_certificate where (?::uuid is null or supplier_id = ?) order by valid_to desc",
                MAP, supplierId, supplierId);
    }

    @Override
    public List<HalalCertificate> activeCerts(UUID supplierId, UUID itemId) {
        return jdbc.query("select " + COLS + " from compliance.halal_certificate where supplier_id = ? and status = 'ACTIVE' "
                + "and (item_id is null or item_id = ?)", MAP, supplierId, itemId);
    }

    @Override
    public void upsertHalalRequired(UUID itemId, boolean required) {
        jdbc.update("insert into compliance.item_compliance(item_id, halal_required) values (?, ?) "
                + "on conflict (item_id) do update set halal_required = excluded.halal_required, updated_at = now()", itemId, required);
    }

    @Override
    public boolean halalRequired(UUID itemId) {
        List<Boolean> r = jdbc.query("select halal_required from compliance.item_compliance where item_id = ?",
                (rs, n) -> rs.getBoolean(1), itemId);
        return !r.isEmpty() && r.get(0);
    }
}
