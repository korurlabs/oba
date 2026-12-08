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

/** The keys that use a playbook, from the refusal of its delete. */
export interface PlaybookUsage {
  /** Open drill tickets that run the playbook, oldest first. */
  ticketKeys: string[];
  /** Vulnerabilities that point at the playbook, in number order. */
  vulnerabilityKeys: string[];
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
 * What still uses a playbook whose delete was refused as in use. The server
 * names the tickets and vulnerabilities, so the reader sees what to point at
 * another playbook first.
 */
export function playbookUsage(error: unknown): PlaybookUsage {
  if (!isApiError(error)) return { ticketKeys: [], vulnerabilityKeys: [] };
  return {
    ticketKeys: keysOf(error.errorValues.ticketKeys),
    vulnerabilityKeys: keysOf(error.errorValues.vulnerabilityKeys),
  };
}
