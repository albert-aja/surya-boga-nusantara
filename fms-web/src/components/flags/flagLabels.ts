/** Plain labels for flag codes the backend raises. A code missing here shows as the code itself. */
export const FLAG_LABELS: Record<string, string> = {
  // Receiving and intake
  LOT_ACCEPTED: "Lot accepted",
  CONDITIONAL_USE_REWORK: "Conditional use — rework needed",
  LOT_REJECTED_RETURN: "Lot rejected — return to supplier",
  SAFE_DRY_STORAGE: "Safe for dry storage",
  MOLD_RISK_HIGH: "High mold risk",
  CLUMPING_RISK: "Clumping risk",
  HALAL_CERT_VALID: "Halal certificate valid",
  HALAL_CERT_EXPIRING_SOON: "Halal certificate expiring soon",
  HALAL_CERT_EXPIRED: "Halal certificate expired",
  HALAL_CERT_MISSING: "Halal certificate missing",
  HALAL_CERT_REVOKED: "Halal certificate revoked",
  // Formulation and mixing
  HYDRATION_OUT_OF_SPEC: "Hydration out of spec",
  MIXER_OVER_CAPACITY: "Mixer over capacity",
  DOSING_ADJUSTED: "Dosing adjusted",
  OUT_OF_CORRECTION_RANGE: "Out of correction range",
  UNDER_SALTED_SPOILAGE_RISK: "Under-salted — spoilage risk",
  NITRITE_LIMIT_EXCEEDED: "Nitrite limit exceeded",
  SEASONING_UNDER_APPLIED: "Seasoning under-applied",
  SEASONING_OVER_APPLIED: "Seasoning over-applied",
  // Thermal
  KILL_STEP_VERIFIED: "Kill step verified",
  UNDER_PROCESSED_HOLD: "Under-processed — hold",
  OVER_PROCESSED_QUALITY_LOSS: "Over-processed — quality loss",
  CORE_TEMP_NOT_REACHED: "Core temperature not reached",
  COOLING_ON_TRACK: "Cooling on track",
  DANGER_ZONE_BREACH_QUARANTINE: "Danger-zone breach — quarantine",
  SLOW_FREEZE_ICE_CRYSTAL_RISK: "Slow freeze — ice crystal risk",
  // Fermentation and drying
  STAGE_LAG: "Lag stage",
  STAGE_ACTIVE: "Active stage",
  STAGE_CONDITIONING: "Conditioning stage",
  STUCK_FERMENTATION: "Stuck fermentation",
  OVER_ACIDIFICATION_RISK: "Over-acidification risk",
  HARVEST_WINDOW_OPEN: "Harvest window open",
  HARVEST_WINDOW_MISSED: "Harvest window missed",
  CONTAMINATION_OR_ANOMALY: "Contamination or anomaly",
  TEMP_DRIFT_WARM: "Temperature drifting warm",
  TEMP_DRIFT_COOL: "Temperature drifting cool",
  TARGET_DRYNESS_HIT: "Target dryness reached",
  REQUIRES_REDRYING: "Needs more drying",
  OVER_DRYING_YIELD_LOSS: "Over-dried — yield loss",
  CASE_HARDENING_RISK: "Case-hardening risk",
  // Frying and cleaning
  OIL_FILTER_NEEDED: "Oil needs filtering",
  OIL_DISCARD_MANDATORY: "Oil must be discarded",
  CIP_VERIFIED: "CIP verified",
  CIP_FAILED_RESANITIZE: "CIP failed — re-sanitize",
  ALLERGEN_CHANGEOVER_BLOCK: "Allergen changeover blocked",
  WET_CLEAN_REQUIRED: "Wet clean required",
  SEQUENCE_OPTIMAL: "Sequence optimal",
  // Packing
  UNDERWEIGHT_LEGAL_STOP: "Underweight — legal stop",
  HIGH_GIVEAWAY_RECALIBRATE_FILLER: "High giveaway — recalibrate filler",
  HIGH_RESIDUAL_OXYGEN: "High residual oxygen",
  SEAL_LEAK_SUSPECTED: "Seal leak suspected",
  BPOM_REG_NO_REQUIRED: "BPOM registration number required",
  BPOM_REG_NO_INVALID: "BPOM registration number invalid",
  // Cold chain
  THERMAL_EXCURSION_MINOR: "Minor temperature excursion",
  THERMAL_EXCURSION_CRITICAL: "Critical temperature excursion",
  TELEMETRY_STALE: "Temperature data stale",
  SHELF_LIFE_LOW: "Shelf life low",
  SHELF_LIFE_EXPIRED: "Shelf life expired",
  // Holds
  LOT_ON_COMPLIANCE_HOLD: "Lot on compliance hold",
  LOT_QUARANTINED: "Lot quarantined",
};

export function flagLabel(code: string): string {
  return FLAG_LABELS[code] ?? code;
}
