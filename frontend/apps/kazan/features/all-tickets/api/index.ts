import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { exactMatch } from "@/lib/exact-match";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type { AllTicketListResponse } from "../schemas";

export async function listAllTickets(params?: Record<string, unknown>) {
  const filtered = filterEmptyValues(params);
  // Serialize array values as comma-separated strings for the backend
  const serialized = filtered
    ? Object.fromEntries(
        Object.entries(filtered).map(([key, value]) => [
          key,
          Array.isArray(value) ? value.join(",") : value,
        ]),
      )
    : undefined;
  const res = await api.get<ApiResponse<AllTicketListResponse[]>>(
    API_ROUTES.allTickets.list,
    { params: serialized },
  );
  return res.data;
}

/**
 * The tickets with the given keys, through the exact `keys` filter of the
 * cross-board list (at most 100 keys, case ignored, sub-tickets included). A
 * key the reader cannot read is left out; the list is in the API's order, not
 * in the order of the keys.
 */
export async function getTicketsByKeys(keys: readonly string[]) {
  return listAllTickets({ keys: [...keys] });
}

/**
 * Resolves a single ticket by its exact human-readable key (e.g. "ACME-45"),
 * through the exact `key` filter of the cross-board list, which lists
 * sub-tickets as well, so deep links to sub-tickets resolve. Null when no
 * ticket on the user's boards has that key.
 */
export async function getTicketByKey(key: string): Promise<AllTicketListResponse | null> {
  const res = await listAllTickets({ key });
  return exactMatch(res.data, key, (ticket) => ticket.key);
}
