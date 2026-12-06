import type { ComplianceRequirement } from "../schemas";

/**
 * The name of whoever last set the requirement's applicability, or null
 * without a decision or once that user is deleted.
 */
export function applicabilityDeciderName(requirement: ComplianceRequirement): string | null {
  const name = [
    requirement.applicabilityUpdatedByFirstName,
    requirement.applicabilityUpdatedByLastName,
  ]
    .filter((part): part is string => !!part && part.trim() !== "")
    .join(" ")
    .trim();
  return name === "" ? null : name;
}
