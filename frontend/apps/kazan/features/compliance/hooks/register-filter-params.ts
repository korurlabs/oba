import { createLoader, parseAsInteger, parseAsString, parseAsStringEnum } from "nuqs/server";
import type { Values } from "nuqs";
import {
  ASSET_CATEGORIES,
  ASSET_SORT_BY,
  ASSET_STATUSES,
  EVIDENCE_SORT_BY,
  EVIDENCE_TYPES,
  RISK_SORT_BY,
  RISK_STATUSES,
  REGISTER_SEARCH_MAX_LENGTH,
  RISK_TREATMENTS,
  SortDirectionSchema,
  type AssetCategory,
  type AssetListParams,
  type AssetSortBy,
  type AssetStatus,
  type EvidenceListParams,
  type EvidenceSortBy,
  type EvidenceType,
  type RiskListParams,
  type RiskSortBy,
  type RiskStatus,
  type RiskTreatment,
  type SortDirection,
} from "../schemas";

/*
 * The URL state of the Assets, Risks and Evidence pages. Kept out of a
 * "use client" module so a server page can parse the same keys. Search,
 * filters and sort go to the server; the heat map cell (`likelihood`,
 * `impact`) narrows the loaded risks in the browser. `selected` is the id of
 * the item whose detail panel is open, so a link opens it too.
 */

const sortDirection = (fallback: SortDirection) =>
  parseAsStringEnum<SortDirection>([...SortDirectionSchema.options]).withDefault(fallback);

export const assetFilterParams = {
  search: parseAsString,
  category: parseAsStringEnum<AssetCategory>([...ASSET_CATEGORIES]),
  status: parseAsStringEnum<AssetStatus>([...ASSET_STATUSES]),
  sortBy: parseAsStringEnum<AssetSortBy>([...ASSET_SORT_BY]).withDefault("key"),
  sortDirection: sortDirection("asc"),
  selected: parseAsString,
};

/** The highest score first, as the register is read: the risks that need action lead. */
export const riskFilterParams = {
  search: parseAsString,
  status: parseAsStringEnum<RiskStatus>([...RISK_STATUSES]),
  treatment: parseAsStringEnum<RiskTreatment>([...RISK_TREATMENTS]),
  asset: parseAsString,
  likelihood: parseAsInteger,
  impact: parseAsInteger,
  sortBy: parseAsStringEnum<RiskSortBy>([...RISK_SORT_BY]).withDefault("score"),
  sortDirection: sortDirection("desc"),
  selected: parseAsString,
};

/** The latest collected first. */
export const evidenceFilterParams = {
  search: parseAsString,
  type: parseAsStringEnum<EvidenceType>([...EVIDENCE_TYPES]),
  sortBy: parseAsStringEnum<EvidenceSortBy>([...EVIDENCE_SORT_BY]).withDefault("collectedAt"),
  sortDirection: sortDirection("desc"),
};

export type AssetFilterParams = Values<typeof assetFilterParams>;
export type RiskFilterParams = Values<typeof riskFilterParams>;
export type EvidenceFilterParams = Values<typeof evidenceFilterParams>;

export const loadAssetFilterParams = createLoader(assetFilterParams);
export const loadRiskFilterParams = createLoader(riskFilterParams);
export const loadEvidenceFilterParams = createLoader(evidenceFilterParams);

/**
 * A trimmed search cut to the server's limit, or undefined when blank, so a
 * blank box sends nothing and a long URL value is never refused.
 */
function searchOf(value: string | null): string | undefined {
  const trimmed = value?.trim().slice(0, REGISTER_SEARCH_MAX_LENGTH).trim();
  return trimmed ? trimmed : undefined;
}

/** The asset list request of the URL state; a missing filter is left out. */
export function toAssetListParams(filters: AssetFilterParams): AssetListParams {
  const params: AssetListParams = { sortBy: filters.sortBy, sortDirection: filters.sortDirection };
  const search = searchOf(filters.search);
  if (search) params.search = search;
  if (filters.category) params.category = filters.category;
  if (filters.status) params.status = filters.status;
  return params;
}

/** The risk list request of the URL state; the heat map cell stays in the browser. */
export function toRiskListParams(filters: RiskFilterParams): RiskListParams {
  const params: RiskListParams = { sortBy: filters.sortBy, sortDirection: filters.sortDirection };
  const search = searchOf(filters.search);
  if (search) params.search = search;
  if (filters.status) params.status = filters.status;
  if (filters.treatment) params.treatment = filters.treatment;
  if (filters.asset) params.assetId = filters.asset;
  return params;
}

/** The evidence list request of the URL state; a missing filter is left out. */
export function toEvidenceListParams(filters: EvidenceFilterParams): EvidenceListParams {
  const params: EvidenceListParams = {
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
  };
  const search = searchOf(filters.search);
  if (search) params.search = search;
  if (filters.type) params.type = filters.type;
  return params;
}
