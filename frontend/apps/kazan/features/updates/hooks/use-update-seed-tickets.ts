"use client";

import { useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { getTicketsByKeys } from "@/features/all-tickets/api";
import type { AllTicketListResponse } from "@/features/all-tickets/schemas";
import { UPDATE_KEYS } from "./query-keys";
import { useDiscardQueriesOnLeave } from "./use-updates";

/** A requested ticket key that could not be resolved, with the server's reason. */
export interface UnresolvedSeedTicket {
  ticketKey: string;
  message: string | null;
}

export interface UpdateSeedTickets {
  /** True until the tickets have either resolved or failed. */
  isLoading: boolean;
  /** The resolved tickets, in the order of the keys. */
  tickets: AllTicketListResponse[];
  /** The keys that did not resolve: unknown, or on a board the reader cannot open. */
  unresolved: UnresolvedSeedTicket[];
}

/**
 * Resolves the tickets a new update starts with (a ticket selection, or the
 * lines of the previous update) in one request. A key the server leaves out,
 * unknown or on a board the reader cannot open, is reported as unresolved
 * without keeping the others off the card; a failed request reports every key
 * with its message.
 *
 * Retries are off: a key that does not resolve is reported on the screen
 * straight away instead of after the default backoff. The tickets are
 * dropped from the cache when the screen is left, so a later selection of
 * the same ticket starts at its current progress.
 */
export function useUpdateSeedTickets(ticketKeys: readonly string[]): UpdateSeedTickets {
  const queryKey = UPDATE_KEYS.seedTickets(ticketKeys);
  useDiscardQueriesOnLeave([queryKey]);
  const query = useQuery({
    queryKey,
    queryFn: () => getTicketsByKeys(ticketKeys),
    enabled: ticketKeys.length > 0,
    retry: false,
  });

  const { data, error, isPending } = query;
  return useMemo(() => {
    if (ticketKeys.length === 0) return { isLoading: false, tickets: [], unresolved: [] };
    if (error) {
      return {
        isLoading: false,
        tickets: [],
        unresolved: ticketKeys.map((ticketKey) => ({ ticketKey, message: error.message })),
      };
    }
    if (isPending) return { isLoading: true, tickets: [], unresolved: [] };
    // The keys filter ignores case, so the tickets are matched to the keys asked the same way.
    const byKey = new Map(
      (data?.data ?? []).map((ticket) => [ticket.key.toUpperCase(), ticket]),
    );
    const tickets: AllTicketListResponse[] = [];
    const unresolved: UnresolvedSeedTicket[] = [];
    for (const ticketKey of ticketKeys) {
      const ticket = byKey.get(ticketKey.toUpperCase());
      if (ticket) tickets.push(ticket);
      else unresolved.push({ ticketKey, message: null });
    }
    return { isLoading: false, tickets, unresolved };
  }, [ticketKeys, data, error, isPending]);
}
