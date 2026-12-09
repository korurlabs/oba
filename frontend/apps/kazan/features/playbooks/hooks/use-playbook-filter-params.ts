"use client";

import { useQueryStates } from "nuqs";
import { playbookFilterParams } from "./playbook-filter-params";

export {
  playbookFilterParams,
  toPlaybookListParams,
  type PlaybookFilterParams,
} from "./playbook-filter-params";

export function usePlaybookFilterParams() {
  return useQueryStates(playbookFilterParams);
}
