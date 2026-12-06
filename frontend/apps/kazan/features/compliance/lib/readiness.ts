import { ComplianceRequirementStatus, type ComplianceReadiness } from "../schemas";
import { NO_VALUE } from "./display";
import { clampPercentage } from "./score-level";

/**
 * The readiness bar's width: the server's percentage within 0 to 100, or 0
 * when nothing is applicable.
 */
export function readinessWidth(readiness: ComplianceReadiness): number {
  return readiness.applicableCount === 0 ? 0 : clampPercentage(readiness.readinessPercentage);
}

/**
 * The readiness as the page prints it: the server's whole percentage with a
 * percent sign, or a dash when nothing is applicable, since 0 % would read as
 * the worst possible readiness.
 */
export function formatReadiness(readiness: ComplianceReadiness): string {
  if (readiness.applicableCount === 0) return NO_VALUE;
  return `${readinessWidth(readiness)}%`;
}

/*
 * One scale for the status chips: implemented in green, partially
 * implemented in amber, not implemented in red, and not applicable muted.
 * The status name is always printed, so colour only ranks it.
 */
export const REQUIREMENT_STATUS_CHIP_CLASSES: Record<ComplianceRequirementStatus, string> = {
  [ComplianceRequirementStatus.IMPLEMENTED]:
    "border-green-600/40 text-green-700 dark:border-green-400/50 dark:text-green-400",
  [ComplianceRequirementStatus.PARTIALLY_IMPLEMENTED]:
    "border-amber-600/40 text-amber-700 dark:border-amber-400/50 dark:text-amber-400",
  [ComplianceRequirementStatus.NOT_IMPLEMENTED]:
    "border-red-600/40 text-red-700 dark:border-red-400/50 dark:text-red-400",
  [ComplianceRequirementStatus.NOT_APPLICABLE]: "text-muted-foreground",
};
