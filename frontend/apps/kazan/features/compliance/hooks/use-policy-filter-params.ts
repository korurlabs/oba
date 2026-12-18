"use client";

import { useQueryStates } from "nuqs";
import { policyFilterParams } from "./register-filter-params";

/** The search, owner filter and sort of the Policies page, from the URL. */
export function usePolicyFilterParams() {
  return useQueryStates(policyFilterParams);
}
