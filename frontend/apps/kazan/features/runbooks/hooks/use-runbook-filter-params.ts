"use client";

import { useQueryStates } from "nuqs";
import { runbookFilterParams } from "./runbook-filter-params";

export {
  runbookFilterParams,
  toRunbookListParams,
  type RunbookFilterParams,
} from "./runbook-filter-params";

export function useRunbookFilterParams() {
  return useQueryStates(runbookFilterParams);
}
