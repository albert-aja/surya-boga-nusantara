package com.sbn.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.item.ItemInfo;
import com.sbn.item.ItemQuery;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.NotFoundException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReleaseRuleServiceUnitTest {

    private static final UUID LOT_ITEM = UUID.randomUUID(), PLAIN_ITEM = UUID.randomUUID();
    private final MemReleaseRuleStore store = new MemReleaseRuleStore();
    private final ItemQuery items = new ItemQuery() {
        public Optional<ItemInfo> find(UUID id) {
            if (id.equals(LOT_ITEM)) return Optional.of(new ItemInfo(id, "BISCUIT", "Biscuit", "PCS", true, false, 180, true, "FINISHED_GOOD"));
            if (id.equals(PLAIN_ITEM)) return Optional.of(new ItemInfo(id, "BOX", "Box", "PCS", false, false, null, true, "PACKAGING"));
            return Optional.empty();
        }
        public Optional<CategoryInfo> findCategory(UUID id) { return Optional.empty(); }
        public boolean isActiveInFactory(UUID itemId, UUID factoryId) { return true; }
        public List<ReorderTarget> activeReorderTargets() { return List.of(); }
    };
    private final ReleaseRuleService service = new ReleaseRuleService(store, items);

    @Test
    void unknownItemIsNotFound() {
        assertThatThrownBy(() -> service.save(UUID.randomUUID(), false, true, null, null)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void flagsNeedALotTrackedItem() {
        assertThatThrownBy(() -> service.save(PLAIN_ITEM, false, true, null, null))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("RELEASE_RULE_NEEDS_LOT_TRACKING");
        assertThatThrownBy(() -> service.save(PLAIN_ITEM, true, false, "MD 1", null))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("RELEASE_RULE_NEEDS_LOT_TRACKING");
        assertThat(service.save(PLAIN_ITEM, false, false, null, null).qaReleaseRequired()).isFalse();
    }

    @Test
    void bpomNeedsARegistrationNumber() {
        assertThatThrownBy(() -> service.save(LOT_ITEM, true, false, "  ", null))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("BPOM_REG_NO_REQUIRED");
    }

    @Test
    void badOrOversizedPatternIsRejected() {
        assertThatThrownBy(() -> service.save(LOT_ITEM, true, false, "MD 1", "("))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("BATCH_PATTERN_INVALID");
        assertThatThrownBy(() -> service.save(LOT_ITEM, true, false, "MD 1", "a".repeat(201)))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("BATCH_PATTERN_INVALID");
        assertThatCode200();
    }

    private void assertThatCode200() {
        assertThat(service.save(LOT_ITEM, true, false, "MD 1", "a".repeat(200)).batchCodePattern()).hasSize(200);
    }

    @Test
    void valuesAreTrimmedAndStored() {
        ReleaseRules r = service.save(LOT_ITEM, true, true, "  MD 123  ", " PRD-\\d+ ");
        assertThat(r.bpomRegNo()).isEqualTo("MD 123");
        assertThat(r.batchCodePattern()).isEqualTo("PRD-\\d+");
        assertThat(service.find(LOT_ITEM)).contains(r);
        assertThat(service.find(UUID.randomUUID())).isEmpty();
    }

    @Test
    void overlongRegistrationNumberIsRejected() {
        assertThatThrownBy(() -> service.save(LOT_ITEM, true, false, "M".repeat(41), null))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("BPOM_REG_NO_INVALID");
    }
}
