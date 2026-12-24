import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { TicketPickerUser } from "../hooks/use-ticket-form";
import type { TicketDetailResponse } from "../schemas";
import { DrillAgentForm, drillAgentOptions, isDrillStartable } from "./ticket-drill-start";

const t = en.ticket.drill.start;

const DRILL = {
  id: "ticket-1",
  type: "DRILL",
  status: "TODO",
  board: { id: "board-1" },
  assignees: [],
} as unknown as TicketDetailResponse;

function user(id: string, kind: "HUMAN" | "AGENT", kazanAccess = true): TicketPickerUser {
  return { id, firstName: id, lastName: "", kind, kazanAccess } as TicketPickerUser;
}

function form(users: TicketPickerUser[], ticket = DRILL, hasUnsavedChanges = false): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
        <DrillAgentForm
          ticket={ticket}
          boardId="board-1"
          users={users}
          hasUnsavedChanges={hasUnsavedChanges}
          onClose={() => undefined}
        />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

/** Whether the Start button, the last one of the form, is disabled. */
function isStartDisabled(html: string): boolean {
  return /\sdisabled=""/.test(html.match(/<button[^>]*>/g)!.at(-1)!);
}

describe("isDrillStartable", () => {
  test("is true only for a drill in To Do on a board", () => {
    expect(isDrillStartable(DRILL)).toBe(true);
    expect(isDrillStartable({ ...DRILL, status: "IN_PROGRESS" })).toBe(false);
    expect(isDrillStartable({ ...DRILL, status: "DONE" })).toBe(false);
    expect(isDrillStartable({ ...DRILL, type: "FEATURE" })).toBe(false);
    expect(isDrillStartable({ ...DRILL, board: undefined })).toBe(false);
  });
});

describe("drillAgentOptions", () => {
  test("offers agents only, and one without Kazan access only when it is on the ticket", () => {
    const users = [
      user("Ada", "HUMAN"),
      user("Builder", "AGENT"),
      user("Closed", "AGENT", false),
      user("Assigned", "AGENT", false),
    ];
    expect(drillAgentOptions(users, ["Assigned"]).map((option) => option.value)).toEqual([
      "Builder",
      "Assigned",
    ]);
  });
});

describe("DrillAgentForm", () => {
  test("chooses the only agent up front", () => {
    const html = form([user("Ada", "HUMAN"), user("Builder", "AGENT")]);
    expect(html).toContain("Builder");
    expect(isStartDisabled(html)).toBe(false);
  });

  test("asks for a choice between several agents", () => {
    const html = form([user("Builder", "AGENT"), user("Tester", "AGENT")]);
    expect(html).toContain(t.agentPlaceholder);
    expect(isStartDisabled(html)).toBe(true);
  });

  test("chooses the agent that is on the ticket", () => {
    const assigned = { ...DRILL, assignees: [{ userId: "Tester" }] } as TicketDetailResponse;
    const html = form([user("Builder", "AGENT"), user("Tester", "AGENT")], assigned);
    expect(html).toContain("Tester");
    expect(isStartDisabled(html)).toBe(false);
  });

  test("says so when the board has no agent", () => {
    expect(form([user("Ada", "HUMAN")])).toContain(t.noAgents);
  });

  test("warns about unsaved changes only when there are any", () => {
    expect(form([user("Builder", "AGENT")], DRILL, true)).toContain(t.unsaved);
    expect(form([user("Builder", "AGENT")])).not.toContain(t.unsaved);
  });
});
