import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type {
  TicketDetailResponse,
  TicketStatusUpdateRequest,
  TicketUpdateRequest,
} from "../schemas";

// The requests go through a stand-in for the API and the toasts are dropped;
// the guard, the mutations and the query cache are real, kept live so the
// dialog's pending state survives between the change and the confirm.
type Sent = { route: "update" | "status"; ticketId: string; body: unknown };

let sent: Sent[];

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  updateTicket: async (_boardId: string, ticketId: string, body: TicketUpdateRequest) => {
    sent.push({ route: "update", ticketId, body });
    return { success: true, message: "ok", data: INCIDENT };
  },
  updateTicketStatus: async (
    _boardId: string,
    ticketId: string,
    body: TicketStatusUpdateRequest,
  ) => {
    sent.push({ route: "status", ticketId, body });
    return { success: true, message: "ok", data: BUG };
  },
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { ...actualSonner.toast, success: () => undefined, error: () => undefined },
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
});

const { useIncidentCloseGuard } = await import("./use-incident-close-guard");
const { toTicketUpdateRequest } = await import("../lib/ticket-update-payload");

const BUG: TicketDetailResponse = {
  id: "ticket-1",
  createdAt: "2026-12-01T10:00:00Z",
  updatedAt: "2026-12-01T10:00:00Z",
  title: "Fix the login",
  key: "WEB-1",
  displayOrder: 0,
  type: "BUG",
  status: "TODO",
  priority: "MEDIUM",
  missionRank: "M",
  percentage: 0,
  hasAgentRuns: false,
  version: 3,
};

const INCIDENT: TicketDetailResponse = {
  ...BUG,
  id: "incident-1",
  key: "WEB-2",
  title: "Login outage",
  type: "INCIDENT",
  status: "IN_PROGRESS",
  priority: "P1",
  version: 7,
};

type Guard = ReturnType<typeof useIncidentCloseGuard>;

/** Renders the guard live; `current()` reads its latest result. */
async function renderGuard(): Promise<{ current: () => Guard; screen: Screen }> {
  let latest: Guard | undefined;
  function Probe() {
    latest = useIncidentCloseGuard();
    return null;
  }
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  const screen = await renderLive(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Probe />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
  const current = (): Guard => {
    if (latest === undefined) throw new Error("the probe did not render");
    return latest;
  };
  return { current, screen };
}

beforeEach(() => {
  sent = [];
});
afterEach(cleanup);

describe("useIncidentCloseGuard", () => {
  test("sends an ordinary status change to the status route with the status alone", async () => {
    const { current, screen } = await renderGuard();

    await screen.act(() => current().guardStatusChange(BUG, "DONE", "board-1"));

    expect(sent).toEqual([{ route: "status", ticketId: "ticket-1", body: { status: "DONE" } }]);
    expect(current().dialogProps.open).toBe(false);
  });

  test("closes an incident with the full ticket built from the dialog's detail", async () => {
    const { current, screen } = await renderGuard();

    let settled = false;
    await screen.act(() => {
      void current()
        .guardStatusChange(INCIDENT, "DONE", "board-1")
        .then(() => {
          settled = true;
        });
    });
    expect(current().dialogProps.open).toBe(true);
    expect(sent).toEqual([]);

    const texts = { rca: "Expired certificate", lessonsLearned: "Alert on expiry" };
    await screen.act(() => current().dialogProps.onConfirm(texts, INCIDENT));
    await screen.settle();

    expect(sent).toEqual([
      {
        route: "update",
        ticketId: "incident-1",
        body: toTicketUpdateRequest(INCIDENT, { status: "DONE", ...texts }),
      },
    ]);
    expect((sent[0]?.body as TicketUpdateRequest).version).toBe(7);
    expect(settled).toBe(true);
    expect(current().dialogProps.open).toBe(false);
  });
});
