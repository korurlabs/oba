import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  DeviceActionRequest,
  DeviceBaseline,
  DeviceBaselineUpdateRequest,
  DeviceActionResult,
  DeviceCommand,
  DeviceCommandQueryRequest,
  DeviceCompliance,
  DeviceDetail,
  DeviceFileVaultKey,
  DeviceListItem,
  DeviceLockRequest,
  DeviceOwnerResult,
  DeviceOwnerUpdateRequest,
  DeviceProfileStatus,
  DeviceQueryRequest,
  DeviceSecretRevealRequest,
} from "../schemas";

/** One page of the organization's Macs, with the page block in `pagination`. */
export async function listDevices(organizationId: string, params: DeviceQueryRequest) {
  const res = await api.get<ApiResponse<DeviceListItem[]>>(API_ROUTES.devices.list, {
    params,
    headers: { "X-Organization-ID": organizationId },
  });
  return res.data;
}

/** One Mac of the organization; another organization's id answers 404 `DEV_NOT_001`. */
export async function getDevice(organizationId: string, deviceId: string) {
  const res = await api.get<ApiResponse<DeviceDetail>>(API_ROUTES.devices.detail(deviceId), {
    headers: { "X-Organization-ID": organizationId },
  });
  return res.data;
}

/** One page of a Mac's commands, with the page block in `pagination`. */
export async function listDeviceCommands(
  organizationId: string,
  deviceId: string,
  params: DeviceCommandQueryRequest
) {
  const res = await api.get<ApiResponse<DeviceCommand[]>>(API_ROUTES.devices.commands(deviceId), {
    params,
    headers: { "X-Organization-ID": organizationId },
  });
  return res.data;
}

/** Where each of the organization's profiles stands on a Mac, ordered by name. */
export async function listDeviceProfiles(organizationId: string, deviceId: string) {
  const res = await api.get<ApiResponse<DeviceProfileStatus[]>>(
    API_ROUTES.devices.profiles(deviceId),
    {
      headers: { "X-Organization-ID": organizationId },
    }
  );
  return res.data;
}

/** A Mac's open Kazan findings, oldest first; another organization's id answers 404 `DEV_NOT_001`. */
export async function getDeviceFindings(organizationId: string, deviceId: string) {
  const res = await api.get<ApiResponse<DeviceCompliance>>(
    API_ROUTES.devices.deviceFindings(deviceId),
    {
      headers: { "X-Organization-ID": organizationId },
    }
  );
  return res.data;
}

/**
 * The open findings of up to 50 Macs in one call, such as one page of the
 * list, in no set order. The ids go as repeated `deviceIds` keys, without
 * brackets, which is how the API binds a list; an id of another organization
 * or of a deleted Mac is left out of the answer.
 */
export async function listDeviceFindings(organizationId: string, deviceIds: string[]) {
  const res = await api.get<ApiResponse<DeviceCompliance[]>>(API_ROUTES.devices.findings, {
    params: { deviceIds },
    paramsSerializer: { indexes: null },
    headers: { "X-Organization-ID": organizationId },
  });
  return res.data;
}

/** Sets or changes the person who uses a Mac. */
export async function assignDeviceOwner(
  organizationId: string,
  deviceId: string,
  data: DeviceOwnerUpdateRequest
) {
  const res = await api.put<ApiResponse<DeviceOwnerResult>>(
    API_ROUTES.devices.owner(deviceId),
    data,
    {
      headers: { "X-Organization-ID": organizationId },
    }
  );
  return res.data;
}

/** The actions an OWNER confirms with the Mac's serial and a reason. */
export type DeviceAction = "lock" | "erase" | "retire";

/** Queues a lock, an erase or a retirement of the Mac; each answers 202 with the queued command. */
export async function runDeviceAction(
  organizationId: string,
  deviceId: string,
  action: DeviceAction,
  data: DeviceActionRequest | DeviceLockRequest
) {
  const res = await api.post<ApiResponse<DeviceActionResult>>(
    API_ROUTES.devices[action](deviceId),
    data,
    {
      headers: { "X-Organization-ID": organizationId },
    }
  );
  return res.data;
}

/**
 * Asks the Mac for fresh inventory now; answers 202 with the commands it
 * queued, none when each kind was still waiting for the Mac.
 */
export async function syncDevice(organizationId: string, deviceId: string) {
  const res = await api.post<ApiResponse<DeviceCommand[]>>(
    API_ROUTES.devices.commandsRefresh(deviceId),
    undefined,
    {
      headers: { "X-Organization-ID": organizationId },
    }
  );
  return res.data;
}

/** Reveals the Mac's current FileVault recovery key; the API marks the answer not to be cached. */
export async function revealFileVaultKey(
  organizationId: string,
  deviceId: string,
  data: DeviceSecretRevealRequest
) {
  const res = await api.post<ApiResponse<DeviceFileVaultKey>>(
    API_ROUTES.devices.fileVaultKeyReveal(deviceId),
    data,
    {
      headers: { "X-Organization-ID": organizationId },
    }
  );
  return res.data;
}

/** The organization's effective baseline: its own, or the defaults with version 0 while it set none. */
export async function getDeviceBaseline(organizationId: string) {
  const res = await api.get<ApiResponse<DeviceBaseline>>(API_ROUTES.devices.baseline, {
    headers: { "X-Organization-ID": organizationId },
  });
  return res.data;
}

/**
 * Replaces the baseline as a whole; OWNER only. A version other than the
 * stored one answers 409 `DEV_STA_005`.
 */
export async function updateDeviceBaseline(
  organizationId: string,
  data: DeviceBaselineUpdateRequest
) {
  const res = await api.put<ApiResponse<DeviceBaseline>>(API_ROUTES.devices.baseline, data, {
    headers: { "X-Organization-ID": organizationId },
  });
  return res.data;
}
