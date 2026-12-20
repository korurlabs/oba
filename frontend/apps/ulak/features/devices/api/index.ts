import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type { DeviceListItem, DeviceQueryRequest } from "../schemas";

/** One page of the organization's Macs, with the page block in `pagination`. */
export async function listDevices(organizationId: string, params: DeviceQueryRequest) {
  const res = await api.get<ApiResponse<DeviceListItem[]>>(API_ROUTES.devices.list, {
    params,
    headers: { "X-Organization-ID": organizationId },
  });
  return res.data;
}
