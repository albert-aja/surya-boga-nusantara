package com.pms.trace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.platform.trace.LotLineage.Direction;
import com.pms.platform.web.BusinessRuleException;
import org.junit.jupiter.api.Test;

class TraceControllerUnitTest {

    @Test
    void directionParsesCaseInsensitivelyAndDefaultsToForward() {
        assertThat(TraceController.parseDirection(null)).isEqualTo(Direction.FORWARD);
        assertThat(TraceController.parseDirection("  ")).isEqualTo(Direction.FORWARD);
        assertThat(TraceController.parseDirection("backward")).isEqualTo(Direction.BACKWARD);
        assertThat(TraceController.parseDirection("Blast_Radius")).isEqualTo(Direction.BLAST_RADIUS);
    }

    @Test
    void unknownDirectionIsRejected() {
        assertThatThrownBy(() -> TraceController.parseDirection("SIDEWAYS")).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("DIRECTION_INVALID");
    }

    @Test
    void depthIsDefaultedAndClamped() {
        assertThat(TraceController.clampDepth(null)).isEqualTo(5);
        assertThat(TraceController.clampDepth(0)).isEqualTo(1);
        assertThat(TraceController.clampDepth(-3)).isEqualTo(1);
        assertThat(TraceController.clampDepth(7)).isEqualTo(7);
        assertThat(TraceController.clampDepth(99)).isEqualTo(10);
    }
}
