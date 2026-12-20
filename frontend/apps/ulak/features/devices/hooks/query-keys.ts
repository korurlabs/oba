import type { DeviceQueryRequest } from "../schemas";

/**
 * Query-key factories for the organization's devices.
 *
 * This module is intentionally NOT marked "use client": the page's server
 * prefetch imports it to fill the cache under the exact keys the client hook
 * uses (see `features/organizations/hooks/query-keys.ts`).
 *
 * Keys start with the organization id, so that `organization(orgId)` matches
 * every page of the list of that organization.
 */
export const DEVICE_KEYS = {
  all: ["devices"] as const,
  organization: (orgId: string) => [...DEVICE_KEYS.all, orgId] as const,
  list: (orgId: string, params: DeviceQueryRequest) =>
    [...DEVICE_KEYS.organization(orgId), "list", params] as const,
};
