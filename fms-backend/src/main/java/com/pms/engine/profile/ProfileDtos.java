package com.pms.engine.profile;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

record ProfileRequest(
        @NotNull UUID factoryId,
        @NotBlank String ruleCode,
        UUID itemId,
        @NotNull LocalDate effectiveFrom,
        @NotNull Map<String, Object> params) { }

record ProfileResponse(UUID id, UUID factoryId, String ruleCode, UUID itemId, int version,
                       LocalDate effectiveFrom, String status, Map<String, Object> params) {
    static ProfileResponse of(ProcessProfile p) {
        return new ProfileResponse(p.getId(), p.getFactoryId(), p.getRuleCode(), p.getItemId(), p.getVersion(),
                p.getEffectiveFrom(), p.getStatus().name(), p.getParams());
    }
}

record ProfileRuleEntry(String code, boolean requiresItem, java.util.List<RuleParamCatalog.ParamField> paramFields) { }
