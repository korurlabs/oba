"use client";

import { useState, useMemo, useCallback, useEffect } from "react";
import { parseAsString, parseAsStringEnum, useQueryStates } from "nuqs";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import type { ViewMode } from "@/components/layout/view-toggle";
import { MissionRank, TicketStatus, TicketStatusSchema, TicketType, TicketPriority } from "@/types/enums";
import type { TicketListResponse } from "@/features/tickets/schemas";
import { ticketKindOf } from "@/features/tickets/lib/ticket-kind";
import {
  useBaselineTicketFilters,
  type TicketFilterBaseline,
} from "@/lib/hooks/use-ticket-filters";
import { useCreateTicket } from "@/features/tickets/hooks/use-tickets";
import {
  useIncidentCloseGuard,
  type IncidentCloseGuardTicket,
} from "@/features/tickets/hooks/use-incident-close-guard";
import { useBoardPreferences } from "@/hooks/use-board-preferences";
import { ticketKeyOrId, useTicketDialogMachine } from "@/hooks/use-ticket-dialog-machine";
import { useLegacyTicketDeepLink } from "@/hooks/use-ticket-deep-link";
import { useCopyTicketLink } from "@/hooks/use-copy-ticket-link";
import { useBoards, BOARD_TREE_PARAMS } from "@/features/boards/hooks/use-boards";
import { flattenBoardsForSelect } from "@/features/boards/hooks/use-board-select";
import type {
  BoardFilterOption,
  TicketFilterPanelProps,
} from "@/features/tickets/components/ticket-filter-panel";
import { useAllTickets } from "./use-all-tickets";
import type { AllTicketListResponse } from "../schemas";
import { CROSS_BOARD_TICKET_COLUMNS_HIDDEN_BY_DEFAULT } from "@/features/tickets/lib/ticket-columns";
import { filterByDrillType } from "@/features/drills/lib/drill-type-filter";

// ── View Mode Persistence ──────────────────────────────────────────

const VIEW_MODE_KEY = "tickets-view-mode";

// ── Variants ───────────────────────────────────────────────────────

/**
 * The cross-board list serves four pages. "tickets" lists every ticket and
 * starts on the user's own; "incidents" lists only INCIDENT tickets and starts
 * on the open ones, with no person filter, because an incident concerns
 * everyone on the board until someone picks it up; "drills" is the drill
 * register, every DRILL ticket, finished ones included, because the register
 * is the drills' history, and it can be narrowed by drill type;
 * "expirations" lists the EXPIRATION tickets, open ones first, soonest
 * expiry on top, so what runs out next is the first row.
 */
export type AllTicketsVariant = "tickets" | "incidents" | "drills" | "expirations";

/** The ticket type a variant pins its list to; none for the plain ticket list. */
export const PINNED_TICKET_TYPE: Record<AllTicketsVariant, TicketType | undefined> = {
  tickets: undefined,
  incidents: TicketType.INCIDENT,
  drills: TicketType.DRILL,
  expirations: TicketType.EXPIRATION,
};

/**
 * Every status but DONE counts as open, so an incident waiting on a third
 * party stays in view and a status added later is open by default.
 */
export const OPEN_STATUSES = TicketStatusSchema.options.filter(
  (status) => status !== TicketStatus.DONE,
);

/** Saved filters and columns live under their own key per page. */
const PREFERENCES_KEY: Record<AllTicketsVariant, string> = {
  tickets: "main",
  incidents: "incidents",
  drills: "drills",
  expirations: "expirations",
};

export interface TicketListSort {
  sortBy: string;
  sortDirection: string;
}

/** The ticket filters' own default order, which the pages without one of their own keep. */
const BOARD_ORDER_SORT: TicketListSort = { sortBy: "displayOrder", sortDirection: "asc" };

/**
 * The server-side order of each page when the URL names none. Expirations
 * puts the soonest expiry first, so a lapsed expiry of an open ticket leads.
 */
const DEFAULT_SORT: Record<AllTicketsVariant, TicketListSort> = {
  tickets: BOARD_ORDER_SORT,
  incidents: BOARD_ORDER_SORT,
  drills: BOARD_ORDER_SORT,
  expirations: { sortBy: "expiration.expiresAt", sortDirection: "asc" },
};

/**
 * The sort as the URL holds it, null where it names none. The ticket filters
 * fill in their own default, which would hide whether the user chose a sort.
 */
const URL_SORT_PARAMS = {
  sortBy: parseAsString,
  sortDirection: parseAsStringEnum(["asc", "desc"]),
};

/** The list request's sort: the one in the URL, each part falling back to the page's default. */
export function ticketListSort(
  variant: AllTicketsVariant,
  urlSort: { sortBy: string | null; sortDirection: string | null },
): TicketListSort {
  const fallback = DEFAULT_SORT[variant];
  return {
    sortBy: urlSort.sortBy ?? fallback.sortBy,
    sortDirection: urlSort.sortDirection ?? fallback.sortDirection,
  };
}

/** The pages list every board of the organization, so their filters are kept per organization. */
const ALL_TICKETS_PREFERENCES = {
  filtersPerOrganization: true,
  columnsHiddenByDefault: CROSS_BOARD_TICKET_COLUMNS_HIDDEN_BY_DEFAULT,
} as const;

// ── Hook ────────────────────────────────────────────────────────────

export type AllTicketsPageState = ReturnType<typeof useAllTicketsPage>;

export function useAllTicketsPage(variant: AllTicketsVariant = "tickets") {
  const startsOnOpen = variant === "incidents" || variant === "expirations";
  const pinnedType = PINNED_TICKET_TYPE[variant];

  const { data: meResponse, isFetched: isMeFetched } = useGetMe();
  const meUserId = meResponse?.data?.id;

  // ── Simple UI state ──────────────────────────────────────────────
  const [viewMode, setViewMode] = useState<ViewMode>("list");

  // ── Dialog state machine ─────────────────────────────────────────
  // Ticket create/edit is a route now. This page is not scoped to a
  // board, so no default board is passed: ticket clicks route with the
  // ticket's own board, and create opens the board-less create route
  // where the user picks a board in the form. The Drills, Incidents and Expirations
  // pages create their own kind of ticket.
  const { openCreateTicketDialog, openCreateSubTicketDialog, openEditTicketDialog, closeDialog } =
    useTicketDialogMachine({ kind: ticketKindOf(pinnedType) ?? undefined });

  // Backwards compatibility for links shared as `?id=<TICKET-KEY>`:
  // resolve the key and forward to the real ticket route.
  useLegacyTicketDeepLink();

  const copyTicketLink = useCopyTicketLink();

  // ── Board preferences (persisted via user preferences API) ────────
  const boardPrefs = useBoardPreferences(PREFERENCES_KEY[variant], ALL_TICKETS_PREFERENCES);

  // ── Filters (URL-synced via nuqs, relative to a baseline) ─────────
  // The baseline is the saved set, even one that filters nothing; without a
  // saved set, Tickets starts on the user's own tickets, Incidents and
  // Expirations on the open ones and Drills on every drill. It is unknown until the
  // user is loaded.
  const filterBaseline = useMemo((): TicketFilterBaseline | null => {
    if (!isMeFetched || !boardPrefs.isMeFetched || !meUserId) return null;
    if (boardPrefs.hasSavedFilterSet && boardPrefs.savedFilters) return boardPrefs.savedFilters;
    if (pinnedType === TicketType.DRILL) return {};
    return startsOnOpen ? { statuses: OPEN_STATUSES } : { assigneeIds: [meUserId] };
  }, [
    isMeFetched,
    boardPrefs.isMeFetched,
    boardPrefs.hasSavedFilterSet,
    boardPrefs.savedFilters,
    meUserId,
    startsOnOpen,
    pinnedType,
  ]);

  const {
    filters,
    setFilters,
    clearFilters,
    resetToBaseline,
    hasChanges: hasFilterChanges,
    activeFilterCount: rawActiveFilterCount,
    isReady: filtersReady,
  } = useBaselineTicketFilters(filterBaseline);
  const [urlSort] = useQueryStates(URL_SORT_PARAMS);

  // The Incidents, Drills and Expirations pages fix the type, so a `types` value
  // left in the URL is neither applied nor counted as an active filter.
  const pinnedTypeFilterCount = pinnedType && (filters.types ?? []).length > 0 ? 1 : 0;

  // Only the Drills page narrows by drill type, so a `drillTypes` value
  // left in the URL elsewhere is neither applied nor counted.
  const drillTypes = variant === "drills" ? filters.drillTypes : null;
  const strayDrillTypeFilterCount =
    variant !== "drills" && (filters.drillTypes ?? []).length > 0 ? 1 : 0;
  const activeFilterCount =
    rawActiveFilterCount - pinnedTypeFilterCount - strayDrillTypeFilterCount;

  // ── Board filter options ─────────────────────────────────────────
  // The sidebar's cached board tree (same query key, no extra request),
  // flattened so a child board is listed under its parent.
  const { data: boardTreeResponse } = useBoards(BOARD_TREE_PARAMS);
  const boardOptions = useMemo(
    (): BoardFilterOption[] =>
      flattenBoardsForSelect(boardTreeResponse?.data ?? []).map((b) => ({
        id: b.id,
        name: b.name,
        prefix: b.prefix,
        color: b.color ?? "",
        depth: b.depth,
      })),
    [boardTreeResponse?.data],
  );

  // ── Data Fetching ────────────────────────────────────────────────
  const ticketParams = useMemo(() => {
    if (!filtersReady || !meUserId) return undefined;
    return {
      search: filters.search,
      statuses: filters.statuses,
      types: pinnedType ? [pinnedType] : filters.types,
      priorities: filters.priorities,
      assigneeIds: filters.assigneeIds,
      reviewerIds: filters.reviewerIds,
      createdByIds: filters.createdByIds,
      labelIds: filters.labelIds,
      boardIds: filters.boardIds,
      dueDateStart: filters.dueDateStart,
      dueDateEnd: filters.dueDateEnd,
      ...ticketListSort(variant, urlSort),
    };
  }, [filtersReady, meUserId, filters, pinnedType, variant, urlSort]);

  const { data: ticketsResponse, isLoading: ticketsLoading } = useAllTickets(
    ticketParams as Record<string, unknown> | undefined,
  );

  const tickets = useMemo(
    (): AllTicketListResponse[] =>
      filterByDrillType((ticketsResponse?.data ?? []) as AllTicketListResponse[], drillTypes),
    [ticketsResponse?.data, drillTypes]
  );

  // ── Mutations ────────────────────────────────────────────────────
  const createTicketMutation = useCreateTicket();

  // ── Handlers ─────────────────────────────────────────────────────

  const findTicketBoardId = useCallback(
    (ticketId: string): string | undefined => {
      for (const t of tickets) {
        if (t.id === ticketId) return t.board?.id;
        for (const sub of t.subTickets ?? []) {
          if (sub.id === ticketId) return sub.board?.id ?? t.board?.id;
        }
      }
      return undefined;
    },
    [tickets],
  );

  const findTicket = useCallback(
    (ticketId: string): IncidentCloseGuardTicket | undefined => {
      for (const t of tickets) {
        if (t.id === ticketId) return t;
        const sub = t.subTickets?.find((candidate) => candidate.id === ticketId);
        if (sub) return sub;
      }
      return undefined;
    },
    [tickets],
  );

  // An incident moved into Done stops at the close dialog first.
  const { guardStatusChange, dialogProps: incidentCloseDialogProps } = useIncidentCloseGuard();

  const handleStatusChange = useCallback(
    async (ticketId: string, newStatus: TicketStatus) => {
      const ticket = findTicket(ticketId);
      const boardId = findTicketBoardId(ticketId);
      if (!ticket || !boardId) return;
      await guardStatusChange(ticket, newStatus, boardId);
    },
    [findTicket, findTicketBoardId, guardStatusChange],
  );

  const handleSubTicketToggle = useCallback(
    async (subTicketId: string, completed: boolean) => {
      const ticket = findTicket(subTicketId);
      const boardId = findTicketBoardId(subTicketId);
      if (!ticket || !boardId) return;
      await guardStatusChange(
        ticket,
        completed ? TicketStatus.DONE : TicketStatus.TODO,
        boardId,
      );
    },
    [findTicket, findTicketBoardId, guardStatusChange],
  );

  const handleQuickAddSubTicket = useCallback(
    async (parentId: string, title: string) => {
      const boardId = findTicketBoardId(parentId);
      if (!boardId) return;
      await createTicketMutation.mutateAsync({
        boardId,
        data: {
          title,
          type: TicketType.FEATURE,
          priority: TicketPriority.MEDIUM,
          status: TicketStatus.TODO,
          missionRank: MissionRank.M,
          parentTicketId: parentId,
        },
      });
    },
    [findTicketBoardId, createTicketMutation],
  );

  const handleTicketClick = useCallback(
    (ticket: TicketListResponse) => {
      openEditTicketDialog(ticket);
    },
    [openEditTicketDialog],
  );

  const handleRequestCreateSubTicket = useCallback(
    (parentId: string) => {
      openCreateSubTicketDialog(ticketKeyOrId(tickets, parentId));
    },
    [openCreateSubTicketDialog, tickets],
  );

  const handleSearchChange = useCallback(
    (value: string | undefined) => {
      setFilters({ search: value || null });
    },
    [setFilters],
  );

  const handleSetViewMode = useCallback(
    (mode: ViewMode) => {
      setViewMode(mode);
      window.localStorage.setItem(VIEW_MODE_KEY, mode);
    },
    [setViewMode],
  );

  // Restore view mode from localStorage
  useEffect(() => {
    const storedViewMode = window.localStorage.getItem(VIEW_MODE_KEY);
    if (storedViewMode === "list" || storedViewMode === "kanban") {
      setViewMode(storedViewMode);
    }
  }, [setViewMode]);

  // ── Derived Values ───────────────────────────────────────────────
  const isLoading = ticketsLoading;

  // Props for the filter panel: Incidents, Drills and Expirations hide the type
  // they fix and offer the reporter, which only this cross-board list can
  // filter by. Drills add their drill type; Incidents offer only the
  // P1 to P3 scale incidents are ranked on.
  const filterPanelOptions = useMemo(
    (): Pick<
      TicketFilterPanelProps,
      "hiddenCategories" | "showReporter" | "showDrillType" | "priorityScale"
    > =>
      pinnedType
        ? {
            hiddenCategories: ["type"],
            showReporter: true,
            showDrillType: variant === "drills",
            priorityScale: variant === "incidents" ? "incident" : "all",
          }
        : { hiddenCategories: [], showReporter: false },
    [pinnedType, variant]
  );

  return {
    variant,

    // UI state
    viewMode,
    setViewMode: handleSetViewMode,

    // Dialog state
    incidentCloseDialogProps,
    openCreateTicketDialog,
    openEditTicketDialog,
    closeDialog,

    // Filters
    filters,
    setFilters,
    clearFilters,
    resetToBaseline,
    hasFilterChanges,
    activeFilterCount,
    boardOptions,
    filterPanelOptions,

    // Board preferences (column/filter persistence)
    boardPrefs,

    // Data
    tickets,
    isLoading,
    ticketsLoading,
    meUserId,

    // Handlers
    handleSearchChange,
    handleStatusChange,
    handleSubTicketToggle,
    handleQuickAddSubTicket,
    handleTicketClick,
    handleCreateTicket: openCreateTicketDialog,
    handleRequestCreateSubTicket,
    copyTicketLink,
  };
}
