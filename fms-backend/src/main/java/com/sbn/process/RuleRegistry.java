package com.sbn.process;

import com.sbn.engine.core.Rule;
import com.sbn.engine.rules.BrineInput;
import com.sbn.engine.rules.BrineRule;
import com.sbn.engine.rules.CipInput;
import com.sbn.engine.rules.CipVerifyRule;
import com.sbn.engine.rules.CoolingInput;
import com.sbn.engine.rules.FermentInput;
import com.sbn.engine.rules.FermentationRule;
import com.sbn.engine.rules.FreezingInput;
import com.sbn.engine.rules.FreezingTimeRule;
import com.sbn.engine.rules.FryingOilInput;
import com.sbn.engine.rules.FryingOilRule;
import com.sbn.engine.rules.PearsonInput;
import com.sbn.engine.rules.PearsonStandardizationRule;
import com.sbn.engine.rules.PuSterilityRule;
import com.sbn.engine.rules.RapidCoolingRule;
import com.sbn.engine.rules.SeasoningInput;
import com.sbn.engine.rules.SeasoningRatioRule;
import com.sbn.engine.rules.ThermalInput;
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
