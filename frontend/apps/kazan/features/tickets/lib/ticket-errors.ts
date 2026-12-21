import { isApiError } from "@oba/shared/api/axios";
import { TICKET_ERROR_CODES } from "../schemas";

/** True when the server refused a create because the ticket had no Mission Rank. */
export function isMissionRankRejected(error: unknown): boolean {
  return isApiError(error, TICKET_ERROR_CODES.validation) && "missionRank" in error.errorValues;
}

/**
 * True when the server refused a write because its control is not a control
 * of this organization, as when the control was deleted while the form was open.
 */
export function isControlRejected(error: unknown): boolean {
  return isApiError(error, TICKET_ERROR_CODES.controlNotFound);
}

/**
 * True when the server refused a write because its playbook is not a live
 * playbook of this organization, as when it was deleted while the form was open.
 */
export function isPlaybookRejected(error: unknown): boolean {
  return isApiError(error, TICKET_ERROR_CODES.playbookNotFound);
}

/** True when the server refused a playbook sent with a ticket that is not an INCIDENT. */
export function isPlaybookNotAllowed(error: unknown): boolean {
  return isApiError(error, TICKET_ERROR_CODES.playbookNotAllowed);
}

/**
 * True when the server refused a write because its vulnerability is not a
 * live vulnerability of this organization, as when it was deleted while the
 * form was open.
 */
export function isVulnerabilityRejected(error: unknown): boolean {
  return isApiError(error, TICKET_ERROR_CODES.vulnerabilityNotFound);
}

/** True when the server refused the expiration's asset, one not active in this organization. */
export function isExpirationAssetRejected(error: unknown): boolean {
  return isApiError(error, TICKET_ERROR_CODES.expirationAssetNotFound);
}
