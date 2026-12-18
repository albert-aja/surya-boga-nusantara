package com.pms.process;

import com.pms.engine.core.Rule;
import com.pms.engine.rules.BrineInput;
import com.pms.engine.rules.BrineRule;
import com.pms.engine.rules.CipInput;
import com.pms.engine.rules.CipVerifyRule;
import com.pms.engine.rules.CoolingInput;
import com.pms.engine.rules.FermentInput;
import com.pms.engine.rules.FermentationRule;
import com.pms.engine.rules.FreezingInput;
import com.pms.engine.rules.FreezingTimeRule;
import com.pms.engine.rules.FryingOilInput;
import com.pms.engine.rules.FryingOilRule;
import com.pms.engine.rules.PearsonInput;
import com.pms.engine.rules.PearsonStandardizationRule;
import com.pms.engine.rules.PuSterilityRule;
import com.pms.engine.rules.RapidCoolingRule;
import com.pms.engine.rules.SeasoningInput;
import com.pms.engine.rules.SeasoningRatioRule;
import com.pms.engine.rules.ThermalInput;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/** The process rules that can be run by code through the process module, with the record each takes as input. */
@Component
class RuleRegistry {

    record Binding(Rule<?> rule, Class<?> inputType) { }

    private final Map<String, Binding> bindings = new LinkedHashMap<>();

    RuleRegistry() {
        add(new PuSterilityRule(), ThermalInput.class);
        add(new RapidCoolingRule(), CoolingInput.class);
        add(new FreezingTimeRule(), FreezingInput.class);
        add(new FryingOilRule(), FryingOilInput.class);
        add(new BrineRule(), BrineInput.class);
        add(new SeasoningRatioRule(), SeasoningInput.class);
        add(new PearsonStandardizationRule(), PearsonInput.class);
        add(new FermentationRule(), FermentInput.class);
        add(new CipVerifyRule(), CipInput.class);
    }

    private void add(Rule<?> rule, Class<?> inputType) {
        bindings.put(rule.code(), new Binding(rule, inputType));
    }

    Optional<Binding> find(String ruleCode) {
        return Optional.ofNullable(ruleCode == null ? null : bindings.get(ruleCode));
    }

    Set<String> codes() {
        return java.util.Collections.unmodifiableSet(bindings.keySet());
    }
}
