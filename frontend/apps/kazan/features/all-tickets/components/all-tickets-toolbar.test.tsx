import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { AllTicketsPageState, AllTicketsVariant } from "../hooks/use-all-tickets-page";
import type { useBoardPreferences } from "@/hooks/use-board-preferences";

// The column, view and filter controls render as empty stand-ins: the test
// reads what the row offers beside them, not their own behaviour.
const actualViewToggle = { ...(await import("@/components/layout/view-toggle")) };
const actualSenseyTable = { ...(await import("@oba/shared/components/sensey-table")) };
const actualFilterPanel = {
  ...(await import("@/features/tickets/components/ticket-filter-panel")),
};

mock.module("@/components/layout/view-toggle", () => ({
  ...actualViewToggle,
  ViewToggle: () => <div />,
}));
mock.module("@oba/shared/components/sensey-table", () => ({
  ...actualSenseyTable,
  ColumnVisibilityToggle: () => <div />,
}));
mock.module("@/features/tickets/components/ticket-filter-panel", () => ({
  ...actualFilterPanel,
  TicketFilterPanel: () => <div />,
}));

afterAll(() => {
  mock.module("@/components/layout/view-toggle", () => actualViewToggle);
  mock.module("@oba/shared/components/sensey-table", () => actualSenseyTable);
  mock.module("@/features/tickets/components/ticket-filter-panel", () => actualFilterPanel);
});

const { AllTicketsToolbar } = await import("./all-tickets-toolbar");

function renderToolbar(variant: AllTicketsVariant): string {
  const page = {
    variant,
    viewMode: "list",
    setViewMode: () => {},
    filters: { search: null },
    setFilters: () => {},
    clearFilters: () => {},
    resetToBaseline: () => {},
    hasFilterChanges: false,
    activeFilterCount: 0,
    boardOptions: [],
    filterPanelOptions: {},
    handleSearchChange: () => {},
    openCreateTicketDialog: () => {},
  } as unknown as AllTicketsPageState;
  const boardPrefs = {
    hasColumnChanges: () => false,
  } as unknown as ReturnType<typeof useBoardPreferences>;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
      <AllTicketsToolbar
        page={page}
        boardPrefs={boardPrefs}
        columnToggleItems={[]}
        columnVisibility={{}}
        onColumnVisibilityChange={() => {}}
        columnOrder={[]}
        onColumnOrderChange={() => {}}
      />
    </NextIntlClientProvider>
  );
}

describe("AllTicketsToolbar", () => {
  test("drills offer Create Drill and no drill type dropdown", () => {
    const html = renderToolbar("drills");
    expect(html).toContain(en.drills.create);
    expect(html).not.toContain(en.ticket.create);
    expect(html).not.toContain('role="combobox"');
  });

  test("incidents offer Create Incident", () => {
    const html = renderToolbar("incidents");
    expect(html).toContain(en.incidentsPage.create);
    expect(html).not.toContain(en.ticket.create);
  });

  test("the ticket list keeps the generic create text", () => {
    expect(renderToolbar("tickets")).toContain(en.ticket.create);
  });

  test("the create button takes the search row's height", () => {
    expect(renderToolbar("drills")).toMatch(/<button[^>]*h-9[^>]*>/);
  });
});
