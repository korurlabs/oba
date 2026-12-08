"use client";

import { useQueryStates } from "nuqs";
import { policyFilterParams } from "./register-filter-params";

/** The search, review-due filter, sort and open detail of the Policies page, from the URL. */
export function usePolicyFilterParams() {
  return useQueryStates(policyFilterParams);
}
