import { isApiError } from "@oba/shared/api/axios";
import { PLAYBOOK_ERROR_CODES } from "../schemas";

export type PlaybookErrorKey = keyof typeof PLAYBOOK_ERROR_CODES;

const KEY_BY_CODE: ReadonlyMap<string, PlaybookErrorKey> = new Map(
  (Object.entries(PLAYBOOK_ERROR_CODES) as [PlaybookErrorKey, string][]).map(([key, code]) => [
    code,
    key,
  ])
);

/**
 * The `playbooks.errors` key of a refused playbook call, or null for any
 * other failure, which the caller reports with the server's own message.
 */
export function playbookErrorKey(error: unknown): PlaybookErrorKey | null {
  if (!isApiError(error) || !error.code) return null;
  return KEY_BY_CODE.get(error.code) ?? null;
}

/** What still uses a playbook, from the refusal of its delete. */
export interface PlaybookUsage {
  /** Open incident and drill tickets that name the playbook, oldest first. */
  ticketKeys: string[];
  /** Systems whose alert route opens incidents with the playbook. */
  alertRouteSystemKeys: string[];
}

/** The non-empty strings of an error value; anything that is not a list gives an empty list. */
export function keysOf(value: unknown): string[] {
  if (!Array.isArray(value)) return [];
  const keys: string[] = [];
  for (const key of value) {
    if (typeof key === "string" && key !== "") keys.push(key);
  }
  return keys;
}

/**
 * What still uses a playbook whose delete was refused as in use. The server
 * names the tickets and the alert route systems, so the reader sees what to
 * point at another playbook first.
 */
export function playbookUsage(error: unknown): PlaybookUsage {
  if (!isApiError(error)) return { ticketKeys: [], alertRouteSystemKeys: [] };
  return {
    ticketKeys: keysOf(error.errorValues.ticketKeys),
    alertRouteSystemKeys: keysOf(error.errorValues.alertRouteSystemKeys),
  };
}

/**
 * The runbook ids a write was refused for: a runbook deleted or of another
 * organization (`KAZ_VAL_095`), or a runbook listed twice (`GEN_VAL_001`).
 * Both name them in errorValues `runbookIds`. Empty for any other failure.
 */
export function refusedRunbookIds(error: unknown): string[] {
  if (!isApiError(error)) return [];
  if (
    error.code === PLAYBOOK_ERROR_CODES.runbookNotFound ||
    error.code === PLAYBOOK_ERROR_CODES.invalid
  ) {
    return keysOf(error.errorValues.runbookIds);
  }
  return [];
}

/**
 * The control ids a playbook write was refused for, because they are no
 * controls of the organization (`KAZ_VAL_108`), named by the server in
 * errorValues `controlIds`. Empty for any other failure.
 */
export function refusedControlIds(error: unknown): string[] {
  if (!isApiError(error) || error.code !== PLAYBOOK_ERROR_CODES.controlNotFound) return [];
  return keysOf(error.errorValues.controlIds);
}
