import type { QueryClient } from "@tanstack/react-query";
import { listDevices } from "../api";
import { DEVICE_KEYS } from "../hooks/query-keys";
import type { DeviceQueryRequest } from "../schemas";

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
