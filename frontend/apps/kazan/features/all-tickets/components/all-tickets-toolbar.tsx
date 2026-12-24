"use client";

import { useTranslations } from "next-intl";
import type { VisibilityState } from "@tanstack/react-table";
import { ViewToggle } from "@/components/layout/view-toggle";
import {
  ColumnVisibilityToggle,
  type ColumnToggleItem,
} from "@oba/shared/components/sensey-table";
import { TicketFilterPanel } from "@/features/tickets/components/ticket-filter-panel";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { AddTicketButton } from "@/components/ui/add-ticket-button";
import type { AllTicketsPageState, AllTicketsVariant } from "../hooks/use-all-tickets-page";
import type { useBoardPreferences } from "@/hooks/use-board-preferences";

/**
 * The create button's text per page. The Drills, Incidents and Expirations
 * pages create only their own kind, so the button names it; the ticket list
 * keeps the generic text.
 */
const CREATE_LABEL_KEY = {
  tickets: null,
  drills: "drills.create",
  incidents: "incidentsPage.create",
  expirations: "expirationsPage.create",
} as const satisfies Record<AllTicketsVariant, string | null>;

/** The search placeholder per page, naming what the page lists. */
const SEARCH_PLACEHOLDER_KEY = {
  tickets: "ticket.searchPlaceholder",
  drills: "drills.searchPlaceholder",
  incidents: "incidentsPage.searchPlaceholder",
  expirations: "expirationsPage.searchPlaceholder",
} as const satisfies Record<AllTicketsVariant, string>;

interface AllTicketsToolbarProps {
  page: AllTicketsPageState;
  boardPrefs: ReturnType<typeof useBoardPreferences>;
  columnToggleItems: ColumnToggleItem[];
  columnVisibility: VisibilityState;
  onColumnVisibilityChange: (visibility: VisibilityState) => void;
  columnOrder: string[];
  onColumnOrderChange: (order: string[]) => void;
}

export function AllTicketsToolbar({
  page,
  boardPrefs,
  columnToggleItems,
  columnVisibility,
  onColumnVisibilityChange,
  columnOrder,
  onColumnOrderChange,
}: AllTicketsToolbarProps) {
  const {
    viewMode,
    setViewMode: onViewModeChange,
    filters,
    setFilters: onFiltersChange,
    clearFilters: onFiltersClear,
    resetToBaseline,
    hasFilterChanges,
    activeFilterCount,
    boardOptions,
    filterPanelOptions,
    variant,
    handleSearchChange: onSearchChange,
    openCreateTicketDialog,
  } = page;

  const t = useTranslations();
  const createLabelKey = CREATE_LABEL_KEY[variant];

  return (
    <div className="px-4 py-2 lg:px-6">
      <div className="flex flex-wrap items-center gap-2 lg:gap-3">
        {/* Search */}
        <SenseySearchInput
          value={filters.search}
          placeholder={t(SEARCH_PLACEHOLDER_KEY[variant])}
          onSearchChange={onSearchChange}
          className="w-40 sm:w-56"
        />

        {/* Spacer */}
        <div className="flex-1" />

        {/* Right side controls */}
        <div className="flex items-center gap-2">
          <ViewToggle view={viewMode} onViewChange={onViewModeChange} />
          <ColumnVisibilityToggle
            columns={columnToggleItems}
            columnVisibility={columnVisibility}
            onColumnVisibilityChange={onColumnVisibilityChange}
            columnOrder={columnOrder}
            onColumnOrderChange={onColumnOrderChange}
            onSave={() => boardPrefs.saveColumns(columnVisibility, columnOrder)}
            onSaveAsDefault={() => boardPrefs.saveColumnsAsDefault(columnVisibility, columnOrder)}
            onReset={() => boardPrefs.resetColumns()}
            saveDisabled={!boardPrefs.hasColumnChanges(columnVisibility, columnOrder)}
            isSaving={boardPrefs.isSaving}
            isOverride={boardPrefs.hasColumnOverride}
            hasDefault={boardPrefs.hasColumnDefault}
            saveTooltip={t("preferences.saveColumnsTooltip")}
          />
          <TicketFilterPanel
            filters={filters}
            onChange={onFiltersChange}
            onClear={onFiltersClear}
            activeCount={activeFilterCount}
            boardId=""
            boardOptions={boardOptions}
            {...filterPanelOptions}
            onSavePreferences={() => boardPrefs.saveFilters(filters)}
            onResetPreferences={async () => {
              if (await boardPrefs.resetFilters()) {
                resetToBaseline();
              }
            }}
            saveDisabled={!hasFilterChanges}
            isSaving={boardPrefs.isSaving}
            hasSavedPreferences={boardPrefs.hasSavedFilterSet}
            saveTooltip={t("preferences.saveFiltersTooltip")}
          />
          <AddTicketButton
            label={createLabelKey ? t(createLabelKey) : undefined}
            onClick={() => openCreateTicketDialog()}
          />
        </div>
      </div>
    </div>
  );
}
