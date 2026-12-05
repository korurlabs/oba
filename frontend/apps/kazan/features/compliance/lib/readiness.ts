import { isApiError } from "@oba/shared/api/axios";
import {
  APPLICABILITY_ERROR_CODES,
  ComplianceRequirementStatus,
  type ApplicabilityFormValues,
  type ApplicabilityRequest,
  type ComplianceReadiness,
  type ComplianceRequirement,
} from "../schemas";

/** Shown in place of a percentage when no requirement is applicable. */
export const NO_READINESS = "–";

/**
 * The readiness as the page prints it: the server's whole percentage with a
 * percent sign, or a dash when nothing is applicable, since 0 % would read as
 * the worst possible readiness.
 */
export function formatReadiness(readiness: ComplianceReadiness): string {
  if (readiness.applicableCount === 0) return NO_READINESS;
  return `${Math.max(0, Math.min(100, readiness.readinessPercentage))}%`;
}

/*
 * One scale for the status chips: met in green, partial and unknown in amber,
 * not met and gap in red, and not applicable muted. The status name is always
 * printed, so colour only ranks it.
 */
export const REQUIREMENT_STATUS_CHIP_CLASSES: Record<ComplianceRequirementStatus, string> = {
  [ComplianceRequirementStatus.MET]:
    "border-green-600/40 text-green-700 dark:border-green-400/50 dark:text-green-400",
  [ComplianceRequirementStatus.PARTIAL]:
    "border-amber-600/40 text-amber-700 dark:border-amber-400/50 dark:text-amber-400",
  [ComplianceRequirementStatus.UNKNOWN]: "text-muted-foreground",
  [ComplianceRequirementStatus.NOT_MET]:
    "border-red-600/40 text-red-700 dark:border-red-400/50 dark:text-red-400",
  [ComplianceRequirementStatus.GAP]:
    "border-red-600/40 border-dashed text-red-700 dark:border-red-400/50 dark:text-red-400",
  [ComplianceRequirementStatus.NOT_APPLICABLE]: "text-muted-foreground",
};

/** The form's starting values for a requirement. */
export function applicabilityFormDefaults(
  requirement: ComplianceRequirement | undefined
): ApplicabilityFormValues {
  return {
    applicable: requirement?.applicable === false ? "no" : "yes",
    justification: requirement?.justification ?? "",
  };
}

/** The request body of the form; a blank justification is sent as null. */
export function applicabilityFormToRequest(values: ApplicabilityFormValues): ApplicabilityRequest {
  const justification = values.justification.trim();
  return {
    applicable: values.applicable === "yes",
    justification: justification === "" ? null : justification,
  };
}

type ApplicabilityErrorKey = keyof typeof APPLICABILITY_ERROR_CODES;

/**
 * The `compliance.soa.errors` key of a refused applicability write, or null
 * for any other failure, which the caller reports with the server's message.
 */
export function applicabilityErrorKey(error: unknown): ApplicabilityErrorKey | null {
  if (!isApiError(error) || !error.code) return null;
  const entry = (
    Object.entries(APPLICABILITY_ERROR_CODES) as [ApplicabilityErrorKey, string][]
  ).find(([, code]) => code === error.code);
  return entry ? entry[0] : null;
}
