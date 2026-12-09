"use client";

import { useQueryStates } from "nuqs";
import { riskFilterParams } from "./register-filter-params";

/** The search, filters and sort of the Risks page, from the URL. */
export function useRiskFilterParams() {
  return useQueryStates(riskFilterParams);
}
