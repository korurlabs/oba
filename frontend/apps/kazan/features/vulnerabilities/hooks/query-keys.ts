import type { VulnerabilityListParams } from "../schemas";

/*
 * Query keys of the vulnerabilities page. Kept out of the "use client" hook
 * files so the page can prefetch under the exact key the list hook reads;
 * imported from a client module, every export would become a client
 * reference that the server cannot call.
 */
export const VULNERABILITY_KEYS = {
  all: ["vulnerabilities"] as const,
  list: (params: VulnerabilityListParams) => [...VULNERABILITY_KEYS.all, "list", params] as const,
};
