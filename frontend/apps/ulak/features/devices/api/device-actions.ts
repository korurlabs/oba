import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type { DeviceActionRequest, DeviceActionResult, DeviceLockRequest } from "../schemas";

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
