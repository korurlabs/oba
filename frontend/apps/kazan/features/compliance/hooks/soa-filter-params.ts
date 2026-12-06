import { createLoader, parseAsString, parseAsStringEnum } from "nuqs/server";
import type { Values } from "nuqs";
import {
  ISO27001_FRAMEWORK_KEY,
  REQUIREMENT_SORT_BY,
  SortDirectionSchema,
  type RequirementListParams,
  RequirementSortBy,
  SortDirection,
} from "../schemas";

/*
 * The URL state of the Statement of Applicability page. Kept out of a
 * "use client" module so the page parses the same keys on the server and
 * prefetches the list the client then reads. Every filter and the sort go to
 * the server.
 */

/** The values of the applicable filter; a missing key lists every requirement. */
export const APPLICABLE_FILTERS = ["yes", "no"] as const;
export type ApplicableFilter = (typeof APPLICABLE_FILTERS)[number];

/** The standard's order, A.5.1 first: the default order of the list. */
export const DEFAULT_REQUIREMENT_SORT_BY: RequirementSortBy = RequirementSortBy.sortOrder;
export const DEFAULT_REQUIREMENT_SORT_DIRECTION: SortDirection = SortDirection.asc;

export const soaFilterParams = {
  search: parseAsString,
  applicable: parseAsStringEnum<ApplicableFilter>([...APPLICABLE_FILTERS]),
  sortBy: parseAsStringEnum<RequirementSortBy>([...REQUIREMENT_SORT_BY]).withDefault(
    DEFAULT_REQUIREMENT_SORT_BY
  ),
  sortDirection: parseAsStringEnum<SortDirection>([...SortDirectionSchema.options]).withDefault(
    DEFAULT_REQUIREMENT_SORT_DIRECTION
  ),
};

export type SoaFilterParams = Values<typeof soaFilterParams>;

/** Parse the URL on the server, with the parsers the client hook uses. */
export const loadSoaFilterParams = createLoader(soaFilterParams);

/**
 * The requirement list request of the URL state. The page and the hook both
 * build it here, so the prefetched list sits under the key the client reads.
 * A blank search and a missing applicable filter are left out.
 */
export function toRequirementListParams(filters: SoaFilterParams): RequirementListParams {
  const params: RequirementListParams = {
    frameworkKey: ISO27001_FRAMEWORK_KEY,
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
  };
  const search = filters.search?.trim();
  if (search) params.search = search;
  if (filters.applicable) params.applicable = filters.applicable === "yes";
  return params;
}
