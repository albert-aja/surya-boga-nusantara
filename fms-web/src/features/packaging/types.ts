import type { FlatPrintPayload, Lang, Localized, NutritionRow } from "../flatprint/types";

export type SpecStatus = "DRAFT" | "IN_REVIEW" | "ACTIVE" | "SUPERSEDED" | "RETIRED";

export interface SpecSummary {
  id: string; itemId: string; itemCode: string; itemName: string; market: string; brand: string; flavorCode: string; sizeCode: string;
  packagingItemId: string | null; currentVersionNo: number | null; currentStatus: SpecStatus | null; latestVersionNo: number;
  latestStatus: SpecStatus; sample: boolean; currentSample: boolean;
}

export interface SpecVersionSummary {
  versionNo: number; status: SpecStatus; sample: boolean; effectiveFrom: string; createdBy: string; submittedBy: string | null;
  approvedBy: string | null; decidedAt: string | null; decisionNote: string | null;
}

export interface SpecDetail { summary: SpecSummary; versions: SpecVersionSummary[] }

/** The content of one spec version: layers 2 to 4, in the keys the backend validator accepts. */
export interface SpecContent {
  brand: string;
  layout_family: string;
  flavor_code: string;
  "2_flavor_recipe": {
    flavor_name?: Localized;
    ingredients_text?: Localized;
    allergens_bold?: Partial<Record<Lang, string[]>>;
    nutrition?: { serving_size?: string; rows?: Partial<NutritionRow>[] };
  };
  "3_pack_size": { size_code: string; net_weight_display?: string; net_volume_display?: string; servings_per_pack: number };
  "4_market_region": {
    languages: Lang[];
    regulatory?: { sni_standard_back?: string | null; bpom_qr_payload?: string | null };
    handling_icons?: string[];
    consumer_care?: Localized;
    importer?: string | null;
    product_of?: string | null;
  };
}

export interface SpecVersion extends SpecVersionSummary { id: string; specId: string; content: SpecContent }

export interface SpecListParams { itemId?: string; brand?: string; flavorCode?: string; market?: string }
export interface VersionInput { effectiveFrom: string; sample: boolean; content: SpecContent }
export interface CreateSpecInput extends VersionInput { itemId: string; market: string; packagingItemId?: string }

export interface PlantProfileInput {
  factoryId: string; plantCode: string; companyName: string; addressLines: string[]; halalCertId: string;
  sharedLineAllergens: Localized; effectiveFrom: string; sample: boolean;
}

export interface PlantProfile extends Omit<PlantProfileInput, "halalCertId"> {
  id: string; versionNo: number; status: SpecStatus; halalCertId: string | null; createdBy: string; submittedBy: string | null;
  approvedBy: string | null; decidedAt: string | null; decisionNote: string | null;
}

/** What the proof endpoint returns: the renderer's payload plus where it came from. */
export type ProofPayload = FlatPrintPayload & {
  proof_meta: { spec_id: string; version_no: number; plant_factory_id: string; content_hash: string; generated_at: string };
};

export interface ProofParams { factoryId?: string; lotId?: string; plantCode?: string }

/** What a work order prints: nothing when {@code kind} is null. */
export interface WorkOrderPackaging {
  kind: "CONVERSION" | "PACKING" | null;
  markets: string[];
  pin: {
    specId: string; versionNo: number; market: string; plantFactoryId: string; plantCode: string; versionStatus: SpecStatus; sample: boolean;
  } | null;
  problem: string | null;
}

export interface LotArtView {
  applicable: boolean;
  art: {
    specId: string; versionNo: number; market: string; plantCode: string; source: "CONVERSION" | "SUPPLIER"; woId: string | null;
    recordedAt: string; sample: boolean;
  } | null;
  choices: { specVersionId: string; specId: string; market: string; versionNo: number; status: SpecStatus }[];
}

export interface RecordArtInput { specVersionId: string; printedForFactoryId: string }
