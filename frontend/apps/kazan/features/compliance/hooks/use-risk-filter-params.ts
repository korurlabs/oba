"use client";

import { useQueryStates } from "nuqs";
import { riskFilterParams } from "./register-filter-params";

/** The search, filters, heat map cell, sort and open detail of the Risks page, from the URL. */
export function useRiskFilterParams() {
  return useQueryStates(riskFilterParams);
}
