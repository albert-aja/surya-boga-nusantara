package com.sbn.iam;

import com.sbn.platform.scope.RoleDirectory;
import com.sbn.platform.scope.ScopeCatalog;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads role grants from {@code iam.staff_scope_grant}. */
@Service
@Transactional(readOnly = true)
class IamRoleDirectory implements RoleDirectory {

    private final JdbcTemplate jdbc;
    private final ScopeCatalog catalog;

    IamRoleDirectory(JdbcTemplate jdbc, ScopeCatalog catalog) {
        this.jdbc = jdbc;
        this.catalog = catalog;
    }

    @Override
    public boolean holdsRole(UUID staffProfileId, UUID roleId, UUID factoryId, UUID warehouseId) {
        return jdbc.query("""
                select g.scope_type, g.scope_id
                  from iam.staff_scope_grant g
                  join iam.staff_profile p on p.id = g.staff_profile_id and p.status = 'ACTIVE'
                 where g.staff_profile_id = ? and g.role_id = ?
                   and g.revoked_at is null
                   and (g.valid_from is null or g.valid_from <= now())
                   and (g.valid_to is null or g.valid_to > now())""",
                (rs, n) -> covers(rs.getString("scope_type"), rs.getObject("scope_id", UUID.class), factoryId, warehouseId),
                staffProfileId, roleId).contains(true);
    }

    private boolean covers(String scopeType, UUID scopeId, UUID factoryId, UUID warehouseId) {
        return switch (scopeType) {
            case "ORG" -> true;
            case "LEGAL_ENTITY" -> factoryId != null && catalog.factoriesOfLegalEntity(scopeId).contains(factoryId);
            case "FACTORY" -> scopeId.equals(factoryId);
            case "WAREHOUSE" -> scopeId.equals(warehouseId);
            default -> false;
        };
    }
}
