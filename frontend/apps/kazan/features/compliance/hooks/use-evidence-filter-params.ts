"use client";

import { useQueryStates } from "nuqs";
import { evidenceFilterParams } from "./register-filter-params";

/** The search, type filter and sort of the Evidence page, from the URL. */
export function useEvidenceFilterParams() {
  return useQueryStates(evidenceFilterParams);
}
