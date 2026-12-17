import { isApiError } from "@oba/shared/api/axios";
import { RUNBOOK_ERROR_CODES } from "../schemas";

export type RunbookErrorKey = keyof typeof RUNBOOK_ERROR_CODES;

const KEY_BY_CODE: ReadonlyMap<string, RunbookErrorKey> = new Map(
  (Object.entries(RUNBOOK_ERROR_CODES) as [RunbookErrorKey, string][]).map(([key, code]) => [
    code,
    key,
  ])
);

/**
 * The `runbooks.errors` key of a refused runbook call, or null for any
 * other failure, which the caller reports with the server's own message.
 */
export function runbookErrorKey(error: unknown): RunbookErrorKey | null {
  if (!isApiError(error) || !error.code) return null;
  return KEY_BY_CODE.get(error.code) ?? null;
}

/** The keys that use a runbook, from the refusal of its delete. */
export interface RunbookUsage {
  /** Open drill tickets that run the runbook, oldest first. */
  ticketKeys: string[];
  /** Vulnerabilities that point at the runbook, in number order. */
  vulnerabilityKeys: string[];
  /** Live playbooks that list the runbook. */
  playbookKeys: string[];
}

/** The non-empty strings of an error value; anything that is not a list gives an empty list. */
function keysOf(value: unknown): string[] {
  if (!Array.isArray(value)) return [];
  const keys: string[] = [];
  for (const key of value) {
    if (typeof key === "string" && key !== "") keys.push(key);
  }
  return keys;
}

/**
 * What still uses a runbook whose delete was refused as in use. The server
 * names the tickets, vulnerabilities and playbooks, so the reader sees what
 * to point at another runbook first.
 */
export function runbookUsage(error: unknown): RunbookUsage {
  if (!isApiError(error)) return { ticketKeys: [], vulnerabilityKeys: [], playbookKeys: [] };
  return {
    ticketKeys: keysOf(error.errorValues.ticketKeys),
    vulnerabilityKeys: keysOf(error.errorValues.vulnerabilityKeys),
    playbookKeys: keysOf(error.errorValues.playbookKeys),
  };
}

/** The controls and assets a runbook write was refused for. */
export interface RunbookRefusedLinks {
  /** Controls deleted or of another organization (`KAZ_VAL_106`). */
  controlIds: string[];
  /** Assets retired, outside the inventory or of another organization (`KAZ_VAL_107`). */
  assetIds: string[];
}

/**
 * The link ids a runbook write was refused for, named by the server in
 * errorValues `controlIds` or `assetIds`. Both are empty for any other failure.
 */
export function refusedRunbookLinks(error: unknown): RunbookRefusedLinks {
  if (!isApiError(error)) return { controlIds: [], assetIds: [] };
  if (error.code === RUNBOOK_ERROR_CODES.controlNotFound) {
    return { controlIds: keysOf(error.errorValues.controlIds), assetIds: [] };
  }
  if (error.code === RUNBOOK_ERROR_CODES.assetNotLinkable) {
    return { controlIds: [], assetIds: keysOf(error.errorValues.assetIds) };
  }
  return { controlIds: [], assetIds: [] };
}
