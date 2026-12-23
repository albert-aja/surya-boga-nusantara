package com.sbn.process;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

record RuleCheckRequest(@NotNull UUID factoryId, @NotBlank String ruleCode, UUID itemId, @NotBlank String subjectType,
                        @NotNull UUID subjectId, @NotNull Instant deviceTime, @NotNull Map<String, Object> input) { }

record FlagResponse(String code, String severity) { }

record RuleCheckResponse(UUID traceId, Map<String, Object> metrics, List<FlagResponse> flags, boolean blocking) { }

record TraceResponse(UUID id, String ruleCode, UUID profileId, int profileVersion, String subjectType, UUID subjectId,
                     Object inputs, Object metrics, Object flags, Instant deviceTime, Instant serverReceivedAt) { }

record RuleEntry(String code, List<RuleInputCatalog.InputField> inputFields, List<com.sbn.engine.profile.RuleParamCatalog.ParamField> paramFields) { }
