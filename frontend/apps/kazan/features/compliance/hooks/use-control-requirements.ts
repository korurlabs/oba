"use client";

import {
  ISO_REQUIREMENTS_PARAMS,
  requirementsByControl,
  type ControlRequirementRef,
} from "../lib/control-requirements";
import type { RequirementListResponse } from "../schemas";
import { useRequirements } from "./use-statement-of-applicability";

const NO_REQUIREMENTS: readonly ControlRequirementRef[] = [];

/*
 * The map of every fetched requirement list, kept while the cache holds that
 * list. Every control on a page reads the same list, so it is turned around
 * once per fetch instead of once per control.
 */
const mapByList = new WeakMap<
  readonly RequirementListResponse[],
  ReadonlyMap<string, readonly ControlRequirementRef[]>
>();

function mapOf(
  requirements: readonly RequirementListResponse[]
): ReadonlyMap<string, readonly ControlRequirementRef[]> {
  const known = mapByList.get(requirements);
  if (known) return known;
  const map = requirementsByControl(requirements);
  mapByList.set(requirements, map);
  return map;
}

/**
 * The Annex A requirements a control meets, read from the Statement of
 * Applicability; `requirements` is undefined until the list has loaded.
 */
export function useControlRequirements(controlId: string) {
  const query = useRequirements(ISO_REQUIREMENTS_PARAMS);
  const list = query.data?.data;
  return {
    requirements: list ? (mapOf(list).get(controlId) ?? NO_REQUIREMENTS) : undefined,
    isPending: query.isPending,
    isError: query.isError,
  };
}
