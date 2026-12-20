"use client";

import { useQuery } from "@tanstack/react-query";
import { listDevices } from "../api";
import type { DeviceQueryRequest } from "../schemas";
import { DEVICE_KEYS } from "./query-keys";

/**
 * Query keys live in the boundary-safe `./query-keys` module (no "use client").
 * Re-exported here for client consumers.
 */
export { DEVICE_KEYS };

/** One page of the organization's Macs; waits for the organization. */
export function useDevices(organizationId: string | null | undefined, params: DeviceQueryRequest) {
  return useQuery({
    queryKey: DEVICE_KEYS.list(organizationId ?? "", params),
    queryFn: () => listDevices(organizationId!, params),
    enabled: !!organizationId,
    // A new page, sort or filter keeps the current rows until its answer
    // arrives, but never the rows of an organization the user just left.
    placeholderData: (previous, previousQuery) =>
      previousQuery?.queryKey[1] === organizationId ? previous : undefined,
  });
}
