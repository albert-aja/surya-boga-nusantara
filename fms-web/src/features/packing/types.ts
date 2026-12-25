export interface Art {
  specId: string;
  specVersionId: string;
  versionNo: number;
  brand: string;
  flavorCode: string;
  itemId: string;
  itemCode: string;
  market: string;
  plantCode: string;
  sample?: boolean;
}

export interface Roll {
  lotId?: string;
  lotNo: string;
  art: Art | null;
  issued: boolean;
}

export interface MatchView {
  required: boolean;
  expected: Art[];
  issued: Roll[];
  last: { id: string; createdAt: string; flagCodes: string; blocking: boolean; stale: boolean; loaded: Roll[] } | null;
}

export interface MatchInput {
  factoryId: string;
  packagingLotIds: string[];
  packagingLotNos: string[];
  deviceTime: string;
}

export interface Blocker {
  code: string;
  message: string;
}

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
