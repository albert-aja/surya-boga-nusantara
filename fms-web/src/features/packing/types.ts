export interface PackCheck {
  id: string;
  checkType: string;
  flagCodes: string;
  blocking: boolean;
  metrics: Record<string, number> | null;
}

export interface NetWeightInput {
  factoryId: string;
  sampleWeightsG: number[];
  unitsInLot?: number;
  deviceTime: string;
}

export interface MapInput {
  factoryId: string;
  o2Pct: number;
  co2Pct?: number;
  sealTestPassed?: boolean;
  deviceTime: string;
}
