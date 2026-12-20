import type { QueryClient } from "@tanstack/react-query";
import { getDevice, listDeviceCommands, listDevices } from "../api";
import { DEVICE_KEYS } from "../hooks/query-keys";
import type { DeviceCommandQueryRequest, DeviceQueryRequest } from "../schemas";

/**
 * Server-side prefetch of a page of devices, under the key and with the api
 * function the client hook uses. Best effort: a refused or failed request is
 * logged and left out of the cache, and the client hook fetches on mount.
 */
export async function prefetchDevices(
  queryClient: QueryClient,
  organizationId: string,
  query: DeviceQueryRequest
): Promise<void> {
  try {
    queryClient.setQueryData(
      DEVICE_KEYS.list(organizationId, query),
      await listDevices(organizationId, query)
    );
  } catch (error) {
    console.error("[devices-page] list prefetch failed, client will refetch:", error);
  }
}

/**
 * Server-side prefetch of one Mac and the page of its command history the URL
 * asks for, under the keys the client hooks use. Best effort, like the list:
 * a 404 is left to the client, which shows the not-found state.
 */
export async function prefetchDevicePage(
  queryClient: QueryClient,
  organizationId: string,
  deviceId: string,
  commandQuery: DeviceCommandQueryRequest
): Promise<void> {
  const [device, commands] = await Promise.allSettled([
    getDevice(organizationId, deviceId),
    listDeviceCommands(organizationId, deviceId, commandQuery),
  ]);
  if (device.status === "fulfilled") {
    queryClient.setQueryData(DEVICE_KEYS.detail(organizationId, deviceId), device.value);
  } else {
    console.error("[device-page] device prefetch failed, client will refetch:", device.reason);
  }
  if (commands.status === "fulfilled") {
    queryClient.setQueryData(
      DEVICE_KEYS.commands(organizationId, deviceId, commandQuery),
      commands.value
    );
  } else {
    console.error("[device-page] commands prefetch failed, client will refetch:", commands.reason);
  }
}
