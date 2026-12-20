"use client";

import { useQuery } from "@tanstack/react-query";
import { getDevice, listDeviceCommands } from "../api";
import type { DeviceCommandQueryRequest } from "../schemas";
import { DEVICE_KEYS } from "./query-keys";

export { DEVICE_KEYS };

/** One Mac of the organization; waits for the organization. */
export function useDevice(organizationId: string | null | undefined, deviceId: string) {
  return useQuery({
    queryKey: DEVICE_KEYS.detail(organizationId ?? "", deviceId),
    queryFn: () => getDevice(organizationId!, deviceId),
    enabled: !!organizationId,
  });
}

/** One page of a Mac's command history; waits for the organization. */
export function useDeviceCommands(
  organizationId: string | null | undefined,
  deviceId: string,
  params: DeviceCommandQueryRequest
) {
  return useQuery({
    queryKey: DEVICE_KEYS.commands(organizationId ?? "", deviceId, params),
    queryFn: () => listDeviceCommands(organizationId!, deviceId, params),
    enabled: !!organizationId,
    // A new page or sort keeps the current rows until its answer arrives.
    placeholderData: (previous) => previous,
  });
}
