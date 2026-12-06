"use client";

import { useQuery } from "@tanstack/react-query";
import { getTicketByKey } from "../api";
import type { AllTicketListResponse } from "../schemas";

const KEYS = {
  all: ["tickets", "by-key"] as const,
  detail: (key: string) => [...KEYS.all, key] as const,
};

export { KEYS as TICKET_BY_KEY_KEYS };

/**
 * Resolves a ticket by its human-readable key (e.g. "SEN-123").
 *
 * Backed by the exact `key` filter of `GET /kazan/tickets`, which resolves
 * ANY ticket — including sub-tickets — scoped to the user's accessible
 * boards. Without a key filter the cross-board list holds root tickets only
 * (`parentTicket IS NULL`), so a search for a sub-ticket's key would find
 * nothing and sub-ticket deep links would never open.
 *
 * The query is gated behind `enabled` so callers can defer fetching until
 * they actually need to resolve a deep link. Retries are disabled because
 * this is a one-shot deep-link resolve — on transient errors we want fast
 * "not found" feedback rather than ~30s of silent backoff. No accessible
 * ticket with that key resolves to `null` so callers treat it as "not
 * found" rather than an exceptional error.
 */
export function useTicketByKey(key: string | null | undefined, options?: { enabled?: boolean }) {
  const normalisedKey = key?.trim() ?? "";
  const enabled = (options?.enabled ?? true) && normalisedKey.length > 0;

  return useQuery({
    queryKey: KEYS.detail(normalisedKey),
    // Null = no accessible ticket with this key: "not found", which callers
    // toast as such. A failed read propagates so React Query's `isError`
    // surfaces it.
    queryFn: (): Promise<AllTicketListResponse | null> => getTicketByKey(normalisedKey),
    enabled,
    // The match is stable for the lifetime of the URL; no need to refetch
    // aggressively while the sheet is open.
    staleTime: 30_000,
    // One-shot deep-link resolve: surface failures immediately.
    retry: false,
  });
}
