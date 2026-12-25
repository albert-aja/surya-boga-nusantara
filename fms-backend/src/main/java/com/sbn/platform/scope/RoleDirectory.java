package com.sbn.platform.scope;

import java.util.UUID;

/** Whether a user currently holds a role where a document lives. */
public interface RoleDirectory {

    /**
     * True when an effective grant of {@code roleId} covers the location: ORG always; LEGAL_ENTITY and FACTORY cover
     * the factory; WAREHOUSE covers only that warehouse. A null factory is covered by ORG grants only.
     */
    boolean holdsRole(UUID staffProfileId, UUID roleId, UUID factoryId, UUID warehouseId);
}
