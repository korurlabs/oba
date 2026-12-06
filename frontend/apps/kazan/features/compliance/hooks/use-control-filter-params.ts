"use client";

import { parseAsString, parseAsStringEnum, useQueryStates } from "nuqs";
import type { Values } from "nuqs";
import {
  CONTROL_CATEGORIES,
  CONTROL_STATUSES,
  type ControlCategory,
  type ControlStatus,
} from "../schemas";

/** The category filter's value for controls without a category. */
export const UNCATEGORIZED = "NONE";

export type ControlCategoryFilter = ControlCategory | typeof UNCATEGORIZED;

/** The ways the control list can be shown, in the toggle's order; cards come first. */
export const CONTROL_VIEWS = ["cards", "list", "kanban"] as const;
export type ControlView = (typeof CONTROL_VIEWS)[number];

/**
 * The URL keys of the control list's filters; a missing key does not narrow the
 * list. `status` is sent to the server, and the controls page parses the same
 * key to prefetch the filtered list. `category` and `search` narrow the
 * loaded list in the browser, since an organization holds at most a few
 * hundred controls; the overview's category rows link here with `category` set.
 * `key` keeps the one control with that exact key, also in the browser; a
 * linked control (from a requirement, for example) opens the list with it, so
 * KCTL-1 does not also bring up KCTL-10 to KCTL-19 as `search` would.
 * `view` picks cards, list or kanban; every filter applies to each of them,
 * and a shared link opens the same view.
 */
export const controlFilterParams = {
  status: parseAsStringEnum<ControlStatus>([...CONTROL_STATUSES]),
  category: parseAsStringEnum<ControlCategoryFilter>([...CONTROL_CATEGORIES, UNCATEGORIZED]),
  search: parseAsString,
  key: parseAsString,
  view: parseAsStringEnum<ControlView>([...CONTROL_VIEWS]).withDefault("cards"),
};

export type ControlFilterParams = Values<typeof controlFilterParams>;

export function useControlFilterParams() {
  return useQueryStates(controlFilterParams);
}

/** The filters behind the filter button that narrow the list: category and status, one each when set. */
export function countControlFilters(
  filters: Pick<ControlFilterParams, "category" | "status">
): number {
  return (filters.category ? 1 : 0) + (filters.status ? 1 : 0);
}
