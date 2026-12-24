import type { QueryClient } from "@tanstack/react-query";
import {
  getDevice,
  getDeviceFindings,
  listDeviceCommands,
  listDeviceFindings,
  listDeviceProfiles,
  listDevices,
} from "../api";
import { DEVICE_KEYS } from "../hooks/query-keys";
import type { DeviceCommandQueryRequest, DeviceQueryRequest } from "../schemas";

/**
 * Server-side prefetch of a page of devices and the compliance of the Macs on
 * it, under the keys and with the api functions the client hooks use. Best
 * effort: a refused or failed request is logged and left out of the cache, and
 * the client hook fetches on mount. The compliance needs the ids of the page,
 * so it waits for the list and is skipped for an empty page, which the API
 * refuses and the client hook does not ask for.
 */
export async function prefetchDevices(
  queryClient: QueryClient,
  organizationId: string,
  query: DeviceQueryRequest
): Promise<void> {
  let deviceIds: string[] = [];
  try {
    const devices = await listDevices(organizationId, query);
    queryClient.setQueryData(DEVICE_KEYS.list(organizationId, query), devices);
    deviceIds = (devices.data ?? []).map((device) => device.id);
  } catch (error) {
    console.error("[devices-page] list prefetch failed, client will refetch:", error);
  }
  if (deviceIds.length === 0) return;
  try {
    queryClient.setQueryData(
      DEVICE_KEYS.compliance(organizationId, deviceIds),
      await listDeviceFindings(organizationId, deviceIds)
    );
  } catch (error) {
    console.error("[devices-page] compliance prefetch failed, client will refetch:", error);
  }
}

/**
 * Server-side prefetch of one Mac, the page of its command history the URL
 * asks for, where each profile stands on it and its open findings, under the keys the client
 * hooks use. Best effort, like the list: a failed request is logged and left
 * to the client, and a 404 shows the client's not-found state.
 */
export async function prefetchDevicePage(
  queryClient: QueryClient,
  organizationId: string,
  deviceId: string,
  commandQuery: DeviceCommandQueryRequest
): Promise<void> {
  const [device, commands, profiles, findings] = await Promise.allSettled([
    getDevice(organizationId, deviceId),
    listDeviceCommands(organizationId, deviceId, commandQuery),
    listDeviceProfiles(organizationId, deviceId),
    getDeviceFindings(organizationId, deviceId),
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
  if (profiles.status === "fulfilled") {
    queryClient.setQueryData(DEVICE_KEYS.profiles(organizationId, deviceId), profiles.value);
  } else {
    console.error("[device-page] profiles prefetch failed, client will refetch:", profiles.reason);
  }
  if (findings.status === "fulfilled") {
    queryClient.setQueryData(DEVICE_KEYS.findings(organizationId, deviceId), findings.value);
  } else {
    console.error("[device-page] findings prefetch failed, client will refetch:", findings.reason);
  }
}
