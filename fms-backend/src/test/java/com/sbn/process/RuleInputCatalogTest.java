package com.sbn.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.rules.BrineInput;
import com.sbn.engine.rules.FryingOilInput;
import com.sbn.engine.rules.ThermalInput;
import com.sbn.process.RuleInputCatalog.InputField;
import com.sbn.process.RuleInputCatalog.InputType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleInputCatalogTest {

    record Bad(Map<String, Object> x) { }

    private static InputField field(List<InputField> fields, String key) {
        return fields.stream().filter(f -> f.key().equals(key)).findFirst().orElseThrow(() -> new AssertionError("no field " + key));
    }

    @Test
    void everyRegisteredRuleMapsCleanly() {
        RuleRegistry registry = new RuleRegistry();
        for (String code : registry.codes()) {
            assertThat(RuleInputCatalog.of(registry.find(code).orElseThrow().inputType())).as(code).isNotEmpty();
        }
    }

    @Test
    void thermalIsOneRequiredReadingGroup() {
        assertThat(RuleInputCatalog.of(ThermalInput.class)).containsExactly(
                new InputField("readings", InputType.GROUP, true, List.of(
                        new InputField("at", InputType.DATETIME, true, List.of()),
                        new InputField("tempC", InputType.NUMBER, true, List.of()))));
    }

    @Test
    void brineOptionalFieldsAreMarked() {
        List<InputField> fields = RuleInputCatalog.of(BrineInput.class);
        assertThat(field(fields, "productWaterMassKg").required()).isFalse();
        assertThat(field(fields, "nitritePpm").required()).isFalse();
        assertThat(field(fields, "saltMassKg").required()).isTrue();
    }

    @Test
    void fryingBatchCountIsInteger() {
        InputField f = field(RuleInputCatalog.of(FryingOilInput.class), "batchCount");
        assertThat(f.type()).isEqualTo(InputType.INTEGER);
        assertThat(f.required()).isTrue();
    }

    @Test
    void unsupportedTypeFailsLoudly() {
        assertThatThrownBy(() -> RuleInputCatalog.of(Bad.class)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Bad").hasMessageContaining("x");
    }
}
