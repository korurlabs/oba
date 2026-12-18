import {
  createLoader,
  createParser,
  parseAsBoolean,
  parseAsInteger,
  parseAsString,
  parseAsStringEnum,
} from "nuqs/server";
import { z } from "zod";
import type { Values } from "nuqs";
import {
  ASSET_CATEGORIES,
  ASSET_DISCOVERY_STATUSES,
  ASSET_PAGE_SIZE_DEFAULT,
  ASSET_PAGE_SIZE_MAX,
  ASSET_SORT_BY,
  ASSET_RESOURCE_TYPES,
  ASSET_SOURCES,
  ASSET_STATUSES,
  ASSET_TABS,
  AssetDiscoveryStatus,
  AssetTab,
  EVIDENCE_SORT_BY,
  EVIDENCE_TYPES,
  POLICY_SORT_BY,
  RISK_SORT_BY,
  RISK_APPROVALS,
  RISK_STATUSES,
  REGISTER_SEARCH_MAX_LENGTH,
  RISK_TREATMENTS,
  SortDirectionSchema,
  type AssetCategory,
  type AssetResourceType,
  type AssetSource,
  type AssetListParams,
  type AssetSortBy,
  type AssetStatus,
  type EvidenceListParams,
  type EvidenceSortBy,
  type EvidenceType,
  type PolicyListParams,
  type PolicySortBy,
  type RiskApproval,
  type RiskListParams,
  type RiskSortBy,
  type RiskStatus,
  type RiskTreatment,
  type SortDirection,
} from "../schemas";

/*
 * The URL state of the Assets, Risks, Policies and Evidence pages. Kept out of a
 * "use client" module so a server page can parse the same keys. Search,
 * filters and sort go to the server.
 */

/*
 * An item id from the URL. The server binds `assetId` as a UUID, so a stale or
 * hand-edited value would fail the whole list; a value that is not one is
 * dropped as if it were absent. `z.guid()` and not `z.uuid()`, since the
 * server accepts ids without an RFC 9562 version.
 */
const idSchema = z.guid();
export const parseAsId = createParser({
  parse: (value: string) => (idSchema.safeParse(value).success ? value : null),
  serialize: (value: string) => value,
});

/**
 * A yes-or-no filter that reads only `true` and `false`; any other value is
 * dropped as if it were absent, where the plain boolean parser would read it
 * as `false` and narrow the list unasked.
 */
const parseAsStrictBoolean = createParser({
  parse: (value: string) => (value === "true" ? true : value === "false" ? false : null),
  serialize: (value: boolean) => String(value),
});

const sortDirection = (fallback: SortDirection) =>
  parseAsStringEnum<SortDirection>([...SortDirectionSchema.options]).withDefault(fallback);

/**
 * The asset list is the one register the server pages: `page` is 1-based and
 * `amount` holds the rows per page. `tab` chooses the inventory or the finds
 * to review; `discoveryStatus` narrows the finds, which are new by default,
 * and `missing` to the finds their source no longer returns, or the others.
 * `owner` keeps the inventory assets a member owns, by user id.
 */
export const assetFilterParams = {
  tab: parseAsStringEnum<AssetTab>([...ASSET_TABS]).withDefault(AssetTab.inventory),
  page: parseAsInteger.withOptions({ scroll: true }).withDefault(1),
  amount: parseAsInteger.withDefault(ASSET_PAGE_SIZE_DEFAULT),
  search: parseAsString,
  category: parseAsStringEnum<AssetCategory>([...ASSET_CATEGORIES]),
  status: parseAsStringEnum<AssetStatus>([...ASSET_STATUSES]),
  source: parseAsStringEnum<AssetSource>([...ASSET_SOURCES]),
  discoveryStatus: parseAsStringEnum<AssetDiscoveryStatus>([...ASSET_DISCOVERY_STATUSES]),
  resourceType: parseAsStringEnum<AssetResourceType>([...ASSET_RESOURCE_TYPES]),
  missing: parseAsBoolean,
  owner: parseAsId,
  sortBy: parseAsStringEnum<AssetSortBy>([...ASSET_SORT_BY]).withDefault("key"),
  sortDirection: sortDirection("asc"),
};

/**
 * The highest score first, as the register is read: the risks that need
 * action lead. `owner` keeps the risks a member owns, by user id.
 * `reviewOverdue` keeps the risks due for review (true) or the others
 * (false).
 */
export const riskFilterParams = {
  search: parseAsString,
  status: parseAsStringEnum<RiskStatus>([...RISK_STATUSES]),
  treatment: parseAsStringEnum<RiskTreatment>([...RISK_TREATMENTS]),
  approval: parseAsStringEnum<RiskApproval>([...RISK_APPROVALS]),
  owner: parseAsId,
  asset: parseAsId,
  control: parseAsId,
  reviewOverdue: parseAsStrictBoolean,
  sortBy: parseAsStringEnum<RiskSortBy>([...RISK_SORT_BY]).withDefault("score"),
  sortDirection: sortDirection("desc"),
};

/** In key order, as policies are cited. `owner` keeps the policies a member owns, by user id. */
export const policyFilterParams = {
  search: parseAsString,
  owner: parseAsId,
  sortBy: parseAsStringEnum<PolicySortBy>([...POLICY_SORT_BY]).withDefault("key"),
  sortDirection: sortDirection("asc"),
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
export type PolicyFilterParams = Values<typeof policyFilterParams>;
export type EvidenceFilterParams = Values<typeof evidenceFilterParams>;

export const loadAssetFilterParams = createLoader(assetFilterParams);
export const loadRiskFilterParams = createLoader(riskFilterParams);
export const loadPolicyFilterParams = createLoader(policyFilterParams);
export const loadEvidenceFilterParams = createLoader(evidenceFilterParams);

/**
 * A trimmed search cut to the server's limit, or undefined when blank, so a
 * blank box sends nothing and a long URL value is never refused.
 */
function searchOf(value: string | null): string | undefined {
  const trimmed = value?.trim().slice(0, REGISTER_SEARCH_MAX_LENGTH).trim();
  return trimmed ? trimmed : undefined;
}

/**
 * The asset list request of the URL state; a missing filter is left out. A
 * page or page size the server would refuse, as a hand-edited URL may hold,
 * is brought into its range instead. The inventory tab sends `inventory` and
 * its own filters; the finds tab sends the review state, new by default,
 * and the missing filter.
 */
export function toAssetListParams(filters: AssetFilterParams): AssetListParams {
  const params: AssetListParams = {
    page: Math.max(1, filters.page),
    amount: Math.min(Math.max(1, filters.amount), ASSET_PAGE_SIZE_MAX),
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
  };
  const search = searchOf(filters.search);
  if (search) params.search = search;
  if (filters.source) params.source = filters.source;
  if (filters.resourceType) params.resourceType = filters.resourceType;
  if (filters.tab === AssetTab.new) {
    params.discoveryStatus = filters.discoveryStatus ?? AssetDiscoveryStatus.NEW;
    if (filters.missing !== null) params.missing = filters.missing;
    return params;
  }
  params.inventory = true;
  if (filters.category) params.category = filters.category;
  if (filters.status) params.status = filters.status;
  if (filters.owner) params.ownerId = filters.owner;
  return params;
}

/** The risk list request of the URL state; a missing filter is left out. */
export function toRiskListParams(filters: RiskFilterParams): RiskListParams {
  const params: RiskListParams = { sortBy: filters.sortBy, sortDirection: filters.sortDirection };
  const search = searchOf(filters.search);
  if (search) params.search = search;
  if (filters.status) params.status = filters.status;
  if (filters.treatment) params.treatment = filters.treatment;
  if (filters.approval) params.approval = filters.approval;
  if (filters.owner) params.ownerId = filters.owner;
  if (filters.asset) params.assetId = filters.asset;
  if (filters.control) params.controlId = filters.control;
  if (filters.reviewOverdue !== null) params.reviewOverdue = filters.reviewOverdue;
  return params;
}

/** The policy list request of the URL state; a missing filter is left out. */
export function toPolicyListParams(filters: PolicyFilterParams): PolicyListParams {
  const params: PolicyListParams = {
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
  };
  const search = searchOf(filters.search);
  if (search) params.search = search;
  if (filters.owner) params.ownerId = filters.owner;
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
