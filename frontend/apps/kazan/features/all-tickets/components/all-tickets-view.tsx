"use client";

import { useTranslations } from "next-intl";
import { Loader2 } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import { AllTicketsToolbar } from "@/features/all-tickets/components/all-tickets-toolbar";
import { AllTicketsList } from "@/features/all-tickets/components/all-tickets-list";
import { AllTicketsKanban } from "@/features/all-tickets/components/all-tickets-kanban";
import {
  useAllTicketsPage,
  type AllTicketsVariant,
} from "@/features/all-tickets/hooks/use-all-tickets-page";
import { EmptyState } from "@oba/ui/sky/page-states";
import { AddTicketButton } from "@/components/ui/add-ticket-button";
import { IncidentCloseDialog } from "@/features/tickets/components/incident-close-dialog";
import { useTicketColumnToggleItems } from "@/features/tickets/hooks/use-ticket-column-toggle-items";

interface AllTicketsViewProps {
  variant?: AllTicketsVariant;
}

export function AllTicketsView({ variant = "tickets" }: AllTicketsViewProps) {
  const t = useTranslations();
  const page = useAllTicketsPage(variant);
  const isIncidents = variant === "incidents";
  const isDrills = variant === "drills";

  // Column visibility/order persisted via user preferences under the page's key
  const { boardPrefs } = page;
  const {
    columnVisibility,
    setColumnVisibility,
    columnOrder,
    setColumnOrder,
  } = boardPrefs;

  const columnToggleItems = useTicketColumnToggleItems({ showDrillType: isDrills });

  return (
    <div className="flex h-full flex-col">
      {/* Toolbar */}
      <AllTicketsToolbar
        page={page}
        boardPrefs={boardPrefs}
        columnToggleItems={columnToggleItems}
        columnVisibility={columnVisibility}
        onColumnVisibilityChange={setColumnVisibility}
        columnOrder={columnOrder}
        onColumnOrderChange={setColumnOrder}
      />

      {/* Content */}
      <div id="table-target" className="flex-1 overflow-auto">
        {page.isLoading ? (
          <div className="flex h-full flex-col items-center justify-center">
            <Loader2 className="text-muted-foreground h-8 w-8 animate-spin" />
            <p className="text-muted-foreground mt-3 text-sm">{t("common.loading")}</p>
          </div>
        ) : page.tickets.length === 0 && page.activeFilterCount === 0 ? (
          <div className="p-4 lg:p-6">
            {isDrills ? (
              <EmptyState
                title={t("drills.emptyTitle")}
                description={t("drills.emptyDescription")}
                action={
                  <AddTicketButton
                    size="default"
                    label={t("drills.create")}
                    onClick={() => page.openCreateTicketDialog()}
                  />
                }
              />
            ) : isIncidents ? (
              <EmptyState
                title={t("incidentsPage.emptyTitle")}
                description={t("incidentsPage.emptyDescription")}
                action={
                  <AddTicketButton
                    size="default"
                    label={t("incidentsPage.create")}
                    onClick={() => page.openCreateTicketDialog()}
                  />
                }
              />
            ) : (
              <EmptyState
                title={t("ticket.noTickets")}
                description={t("allTicketsPage.emptyDescription")}
              />
            )}
          </div>
        ) : page.tickets.length === 0 ? (
          <div className="flex flex-col items-center justify-center py-16 text-center">
            <p className="text-muted-foreground text-sm">{t("filters.noResults")}</p>
            <Button variant="outline" className="mt-4" onClick={page.clearFilters}>
              {t("filters.clearAll")}
            </Button>
          </div>
        ) : page.viewMode === "list" ? (
          <AllTicketsList
            search={page.filters.search}
            tickets={page.tickets}
            onTicketClick={page.handleTicketClick}
            onCreateTicket={() => page.handleCreateTicket()}
            onCopyLink={page.copyTicketLink}
            isLoading={page.ticketsLoading}
            columnVisibility={columnVisibility}
            onColumnVisibilityChange={setColumnVisibility}
            columnOrder={columnOrder}
            onColumnOrderChange={setColumnOrder}
            showDrillType={isDrills}
          />
        ) : (
          <AllTicketsKanban
            search={page.filters.search}
            tickets={page.tickets}
            onStatusChange={page.handleStatusChange}
            onTicketClick={page.handleTicketClick}
            onSubTicketClick={page.handleTicketClick}
            onCreateTicket={page.handleCreateTicket}
            onSubTicketToggle={page.handleSubTicketToggle}
            onRequestCreateSubTicket={page.handleRequestCreateSubTicket}
            isLoading={page.ticketsLoading}
          />
        )}
      </div>

      <IncidentCloseDialog {...page.incidentCloseDialogProps} />
    </div>
  );
}
