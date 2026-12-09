import {
  ISO27001_FRAMEWORK_KEY,
  RequirementSortBy,
  SortDirection,
  type RequirementListParams,
  type RequirementListResponse,
} from "../schemas";

/**
 * The Statement of Applicability in the standard's order, A.5.1 first. The
 * requirements a control meets are read from it, under the key the
 * Requirements page reads by default, so both share one request.
 */
export const ISO_REQUIREMENTS_PARAMS: RequirementListParams = {
  frameworkKey: ISO27001_FRAMEWORK_KEY,
  sortBy: RequirementSortBy.code,
  sortDirection: SortDirection.asc,
};

/** An Annex A requirement as a control shows it: its code, linked to its page, and its title. */
export interface ControlRequirementRef {
  id: string;
  code: string;
  title: string;
}

/**
 * The requirements each control meets, by control id, in the order of
 * `requirements`. The control list carries no requirement links, while each
 * requirement lists its controls, so the map turns that list around. A
 * control no requirement lists is absent from the map.
 */
export function requirementsByControl(
  requirements: readonly RequirementListResponse[]
): ReadonlyMap<string, readonly ControlRequirementRef[]> {
  const byControl = new Map<string, ControlRequirementRef[]>();
  for (const requirement of requirements) {
    const ref: ControlRequirementRef = {
      id: requirement.id,
      code: requirement.code,
      title: requirement.title,
    };
    for (const control of requirement.controls) {
      const refs = byControl.get(control.id);
      if (refs) refs.push(ref);
      else byControl.set(control.id, [ref]);
    }
  }
  return byControl;
}
