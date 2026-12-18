package com.pms.coldchain;

import com.pms.platform.scope.ScopeCatalog;
import com.pms.platform.scope.ScopeGuard;
import com.pms.platform.web.NotFoundException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** A warehouse request is valid only when the warehouse exists, belongs to the claimed factory, and the caller holds the grant there. */
@Component
class WarehouseAccess {

    interface FactoryOfWarehouse {
        Optional<UUID> factoryOf(UUID warehouseId);
    }

    interface Grant {
        boolean can(String permission, UUID factoryId, UUID warehouseId);
    }

    private final FactoryOfWarehouse factoryOf;
    private final Grant grant;

    @Autowired
    WarehouseAccess(ScopeCatalog catalog, ScopeGuard scope) {
        this(catalog::factoryOfWarehouse, scope::canWarehouse);
    }

    WarehouseAccess(FactoryOfWarehouse factoryOf, Grant grant) {
        this.factoryOf = factoryOf;
        this.grant = grant;
    }

    void require(String permission, UUID factoryId, UUID warehouseId) {
        boolean belongs = factoryOf.factoryOf(warehouseId).map(f -> f.equals(factoryId)).orElse(false);
        if (!belongs || !grant.can(permission, factoryId, warehouseId)) throw new NotFoundException("Warehouse not found");
    }
}
