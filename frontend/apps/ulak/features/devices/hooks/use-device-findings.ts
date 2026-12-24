"use client";

import { useQuery } from "@tanstack/react-query";
import type { ApiResponse } from "@oba/shared/schema";
import { getDeviceFindings, listDeviceFindings } from "../api";
import type { DeviceCompliance } from "../schemas";
import { DEVICE_KEYS } from "./query-keys";

export { DEVICE_KEYS };

/** A Mac's open Kazan findings; waits for the organization. */
export function useDeviceFindings(organizationId: string | null | undefined, deviceId: string) {
  return useQuery({
    queryKey: DEVICE_KEYS.findings(organizationId ?? "", deviceId),
    queryFn: () => getDeviceFindings(organizationId!, deviceId),
    enabled: !!organizationId,
  });
}

/**
 * Indexes the answer by device. Kept outside the hook, so React Query reuses
 * the map until the data changes and the table's columns do not rebuild on
 * every render.
 */
export function complianceByDevice(
  response: ApiResponse<DeviceCompliance[]>
): Map<string, DeviceCompliance> {
  return new Map((response.data ?? []).map((row) => [row.deviceId, row]));
}

/**
 * The compliance of the Macs one page of the list shows, in one request for
 * the page rather than one per row. Waits for the organization and for at
 * least one Mac, since the API refuses an empty set.
 */
export function useDeviceCompliance(
  organizationId: string | null | undefined,
  deviceIds: readonly string[]
) {
  return useQuery({
    queryKey: DEVICE_KEYS.compliance(organizationId ?? "", deviceIds),
    queryFn: () => listDeviceFindings(organizationId!, [...deviceIds]),
    enabled: !!organizationId && deviceIds.length > 0,
    select: complianceByDevice,
  });
}
