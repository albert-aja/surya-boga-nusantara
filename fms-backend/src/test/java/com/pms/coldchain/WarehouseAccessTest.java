package com.pms.coldchain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.platform.web.NotFoundException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WarehouseAccessTest {

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), WH_A = UUID.randomUUID(), WH_B = UUID.randomUUID();
    private final Map<UUID, UUID> factoryOf = Map.of(WH_A, A, WH_B, B);
    private boolean granted = true;
    private final WarehouseAccess access = new WarehouseAccess(w -> Optional.ofNullable(factoryOf.get(w)), (perm, f, w) -> granted);

    @Test
    void warehouseOfTheClaimedFactoryWithTheGrantIsAllowed() {
        assertThatCode(() -> access.require("COLD_RECORD", A, WH_A)).doesNotThrowAnyException();
    }

    @Test
    void aWarehouseOfAnotherFactoryIsNotFoundEvenWithAGrantInTheClaimedFactory() {
        assertThatThrownBy(() -> access.require("COLD_RECORD", A, WH_B)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void anUnknownWarehouseIsNotFound() {
        assertThatThrownBy(() -> access.require("COLD_VIEW", A, UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void withoutTheGrantItIsNotFound() {
        granted = false;
        assertThatThrownBy(() -> access.require("COLD_VIEW", A, WH_A)).isInstanceOf(NotFoundException.class);
    }
}
