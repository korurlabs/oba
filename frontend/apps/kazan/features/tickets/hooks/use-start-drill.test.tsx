import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import type { TicketDetailResponse, TicketUpdateRequest } from "../schemas";

// The requests go through a stand-in for the API and the toasts are recorded.
let updates: TicketUpdateRequest[];
let starts: string[];
let toasts: string[];
let failure: Error | null;
let reloads: string[];
let started: string[];

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  updateTicket: async (_boardId: string, _ticketId: string, body: TicketUpdateRequest) => {
    updates.push(body);
    if (failure) throw failure;
    return { success: true, message: "ok", data: { ...DRILL, version: 4 } };
  },
  startTicketAgent: async (_boardId: string, _ticketId: string, agentUserId: string) => {
    starts.push(agentUserId);
    if (failure) throw failure;
    return { success: true, message: "ok" };
  },
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    ...actualSonner.toast,
    success: (message: string) => toasts.push(message),
    error: (message: string) => toasts.push(message),
  },
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
});

const { TICKET_KEYS } = await import("./use-tickets");
const { useStartDrill } = await import("./use-start-drill");

const t = en.ticket.drill.start;
const DRILL = {
  id: "ticket-1",
  title: "Database server deleted",
  type: "DRILL",
  status: "TODO",
  priority: "HIGH",
  missionRank: "M",
  percentage: 0,
  version: 3,
  assignees: [{ userId: "person-1" }, { userId: "agent-1" }],
  drill: { type: "RESPONSE_EXERCISE", playbookId: "pb-1", scenario: "Server deleted" },
} as TicketDetailResponse;

function start(queryClient: QueryClient, agentUserId: string): Promise<void> {
  let mutation: ReturnType<typeof useStartDrill> | undefined;
  function Probe() {
    mutation = useStartDrill("board-1", DRILL, {
      onStarted: (agentUserId) => started.push(agentUserId),
      onVersionConflict: async (boardId, ticketId) => {
        reloads.push(`${boardId}/${ticketId}`);
      },
    });
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Probe />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  return mutation!.mutateAsync(agentUserId);
}

function apiError(code: string): ApiError {
  return new ApiError("refused by the server", { status: 409, code });
}

beforeEach(() => {
  updates = [];
  starts = [];
  toasts = [];
  failure = null;
  reloads = [];
  started = [];
});

describe("useStartDrill", () => {
  test("assigns a new agent next to the present assignees and keeps the drill as it was", async () => {
    const queryClient = new QueryClient();
    await start(queryClient, "agent-2");

    expect(starts).toEqual([]);
    expect(updates).toHaveLength(1);
    expect(updates[0]!.assigneeIds).toEqual(["person-1", "agent-1", "agent-2"]);
    expect(updates[0]!.drill?.scenario).toBe("Server deleted");
    expect(updates[0]!.version).toBe(3);
    const cached = queryClient.getQueryData<{ data: TicketDetailResponse }>(
      TICKET_KEYS.detail("board-1", "ticket-1")
    );
    expect(cached?.data.version).toBe(4);
    expect(started).toEqual(["agent-2"]);
    expect(toasts).toEqual([t.requested]);
  });

  test("starts an agent that is already assigned without changing the ticket", async () => {
    await start(new QueryClient(), "agent-1");

    expect(starts).toEqual(["agent-1"]);
    expect(updates).toEqual([]);
    expect(toasts).toEqual([t.requested]);
  });

  test("marks the lists and boards stale, so they show the new assignee", async () => {
    const queryClient = new QueryClient();
    const listKey = TICKET_KEYS.list("board-1", {});
    queryClient.setQueryData(listKey, { data: [] });
    await start(queryClient, "agent-2");

    expect(queryClient.getQueryState(listKey)?.isInvalidated).toBe(true);
  });

  test("loads the ticket again when someone else saved it meanwhile", async () => {
    failure = apiError("KAZ_STA_043");
    await expect(start(new QueryClient(), "agent-2")).rejects.toBe(failure);

    expect(reloads).toEqual(["board-1/ticket-1"]);
    expect(toasts).toEqual([en.kazan.tickets.messages.versionOutdated]);
  });

  test("keeps the open form as it is after any other refusal", async () => {
    failure = apiError("KAY_AGW_016");
    await expect(start(new QueryClient(), "agent-2")).rejects.toBe(failure);

    expect(reloads).toEqual([]);
    expect(started).toEqual([]);
  });

  test.each([
    ["KAY_AGW_011", t.refusals.agentNotStartable],
    ["KAY_AGW_016", t.refusals.alreadyRunning],
    ["KAY_AGW_031", t.refusals.notToDo],
    ["KAY_AGW_032", t.refusals.planApproved],
  ])("explains the refusal %s", async (code, words) => {
    failure = apiError(code);
    await expect(start(new QueryClient(), "agent-1")).rejects.toBe(failure);

    expect(toasts).toEqual([words]);
  });

  test("shows the server's message for a refusal without words of its own", async () => {
    failure = apiError("GEN_API_004");
    await expect(start(new QueryClient(), "agent-1")).rejects.toBe(failure);

    expect(toasts).toEqual([failure.message]);
  });
});
