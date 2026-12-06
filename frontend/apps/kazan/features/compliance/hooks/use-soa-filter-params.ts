"use client";

import { useQueryStates } from "nuqs";
import { soaFilterParams } from "./soa-filter-params";

export {
  APPLICABLE_FILTERS,
  DEFAULT_REQUIREMENT_SORT_BY,
  DEFAULT_REQUIREMENT_SORT_DIRECTION,
  soaFilterParams,
  toRequirementListParams,
  type ApplicableFilter,
  type SoaFilterParams,
} from "./soa-filter-params";

/** The search, applicable filter and sort of the Requirements page, from the URL. */
export function useSoaFilterParams() {
  return useQueryStates(soaFilterParams);
}
