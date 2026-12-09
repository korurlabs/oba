import { z } from "zod";
import {
  AssetSortBy,
  EvidenceSortBy,
  ISO27001_FRAMEWORK_KEY,
  PolicySortBy,
  RequirementSortBy,
  RiskSortBy,
  SortDirection,
  type AssetListParams,
  type EvidenceListParams,
  type PolicyListParams,
  type RequirementListParams,
  type RiskListParams,
} from "../schemas";

/*
 * The list requests an item page finds its item with, through the exact `key`
 * filter of the register's list. Kept out of a "use client" module so the
 * server page prefetches under the very key the client view reads.
 */

/*
 * An asset page addressed by id rather than key: a find has no key until it
 * joins the inventory. `z.guid()` and not `z.uuid()`, since the server
 * accepts ids without an RFC 9562 version.
 */
const itemIdSchema = z.guid();

/** True when an asset page's reference is an id, not a key. */
export function isItemId(ref: string): boolean {
  return itemIdSchema.safeParse(ref).success;
}

/** The asset list narrowed to the one asset with this key: a page of one row. */
export function assetByKeyParams(key: string): AssetListParams {
  return {
    page: 1,
    amount: 1,
    key,
    sortBy: AssetSortBy.key,
    sortDirection: SortDirection.asc,
  };
}

/** The risk list narrowed to the one risk with this key. */
export function riskByKeyParams(key: string): RiskListParams {
  return { key, sortBy: RiskSortBy.score, sortDirection: SortDirection.desc };
}

/** The policy list narrowed to the one policy with this key. */
export function policyByKeyParams(key: string): PolicyListParams {
  return { key, sortBy: PolicySortBy.key, sortDirection: SortDirection.asc };
}

/** The evidence list narrowed to the one item with this key. */
export function evidenceByKeyParams(key: string): EvidenceListParams {
  return { key, sortBy: EvidenceSortBy.collectedAt, sortDirection: SortDirection.desc };
}

/**
 * The requirement list narrowed to the ISO 27001 requirement with this code.
 * A requirement's key is the framework key, a slash and the code, such as
 * ISO27001:2022/A.8.13.
 */
export function requirementByCodeParams(code: string): RequirementListParams {
  return {
    frameworkKey: ISO27001_FRAMEWORK_KEY,
    key: `${ISO27001_FRAMEWORK_KEY}/${code}`,
    sortBy: RequirementSortBy.code,
    sortDirection: SortDirection.asc,
  };
}
