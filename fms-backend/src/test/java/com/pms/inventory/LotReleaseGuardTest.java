package com.pms.inventory;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.platform.compliance.LotReleaseBlocker;
import com.pms.platform.web.BusinessRuleException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LotReleaseGuardTest {

    private static LotReleaseGuard guard(LotReleaseBlocker... blockers) {
        return new LotReleaseGuard(() -> List.of(blockers).stream());
    }

    @Test
    void noBlockersAllowsRelease() {
        assertThatCode(() -> guard().requireReleasable(UUID.randomUUID())).doesNotThrowAnyException();
    }

    @Test
    void blockerWithNoObjectionAllowsRelease() {
        assertThatCode(() -> guard(lot -> Optional.empty()).requireReleasable(UUID.randomUUID())).doesNotThrowAnyException();
    }

    @Test
    void blockerWithReasonRefusesWithCoded422() {
        assertThatThrownBy(() -> guard(lot -> Optional.of("held for Halal")).requireReleasable(UUID.randomUUID()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("held for Halal")
                .extracting("code").isEqualTo("LOT_ON_COMPLIANCE_HOLD");
    }
}
