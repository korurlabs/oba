import type { DeviceCommandQueryRequest, DeviceQueryRequest } from "../schemas";

/**
 * Query-key factories for the organization's devices.
 *
 * This module is intentionally NOT marked "use client": the page's server
 * prefetch imports it to fill the cache under the exact keys the client hook
 * uses (see `features/organizations/hooks/query-keys.ts`).
 *
 * Keys start with the organization id, so that `organization(orgId)` matches
 * every list, device, command page, profile list, findings and the baseline of that organization, and `lists(orgId)`
 * every page of the list.
 */
export const DEVICE_KEYS = {
  all: ["devices"] as const,
  organization: (orgId: string) => [...DEVICE_KEYS.all, orgId] as const,
  lists: (orgId: string) => [...DEVICE_KEYS.organization(orgId), "list"] as const,
  list: (orgId: string, params: DeviceQueryRequest) =>
    [...DEVICE_KEYS.lists(orgId), params] as const,
  detail: (orgId: string, deviceId: string) =>
    [...DEVICE_KEYS.organization(orgId), "detail", deviceId] as const,
  deviceCommands: (orgId: string, deviceId: string) =>
    [...DEVICE_KEYS.organization(orgId), "commands", deviceId] as const,
  commands: (orgId: string, deviceId: string, params: DeviceCommandQueryRequest) =>
    [...DEVICE_KEYS.deviceCommands(orgId, deviceId), params] as const,
  profiles: (orgId: string, deviceId: string) =>
    [...DEVICE_KEYS.organization(orgId), "profiles", deviceId] as const,
  findings: (orgId: string, deviceId: string) =>
    [...DEVICE_KEYS.organization(orgId), "findings", deviceId] as const,
  compliance: (orgId: string, deviceIds: readonly string[]) =>
    [...DEVICE_KEYS.organization(orgId), "compliance", deviceIds] as const,
  baseline: (orgId: string) => [...DEVICE_KEYS.organization(orgId), "baseline"] as const,
};
