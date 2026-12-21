import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import type {
  TicketDetailResponse,
  TicketStatusUpdateRequest,
  TicketUpdateRequest,
} from "../schemas";

// The requests go through a stand-in for the API and the toasts are recorded;
// the hooks, the query cache and the messages are real.
type Toast = { kind: "success" | "error"; message: string };
type Sent = { route: "update" | "status"; ticketId: string; body: unknown };

let sent: Sent[];
let toasts: Toast[];
let answer: () => Promise<ApiResponse<TicketDetailResponse>>;

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  updateTicket: (_boardId: string, ticketId: string, body: TicketUpdateRequest) => {
    sent.push({ route: "update", ticketId, body });
    return answer();
  },
  updateTicketStatus: (_boardId: string, ticketId: string, body: TicketStatusUpdateRequest) => {
    sent.push({ route: "status", ticketId, body });
    return answer();
  },
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    ...actualSonner.toast,
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
});

const { TICKET_KEYS, useUpdateTicket, useUpdateTicketStatus } = await import("./use-tickets");
const { toTicketUpdateRequest } = await import("../lib/ticket-update-payload");

const messages = en.kazan.tickets.messages;
const DETAIL_KEY = TICKET_KEYS.detail("board-1", "ticket-1");

const DETAIL: TicketDetailResponse = {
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

/** A cache holding the ticket's detail, so the optimistic patch and its rollback can be seen. */
function newCache(): QueryClient {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  queryClient.setQueryData(DETAIL_KEY, { success: true, message: "ok", data: DETAIL });
  return queryClient;
}

function cachedStatus(queryClient: QueryClient): string | undefined {
  return queryClient.getQueryData<ApiResponse<TicketDetailResponse>>(DETAIL_KEY)?.data?.status;
}

function isStale(queryClient: QueryClient): boolean {
  return queryClient.getQueryState(DETAIL_KEY)?.isInvalidated ?? false;
}

/** Renders once to obtain the hook's result, bound to the given cache. */
function renderHook<T>(queryClient: QueryClient, useHook: () => T): T {
  let result: T | undefined;
  function Probe() {
    result = useHook();
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Probe />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  if (result === undefined) throw new Error("the probe did not render");
  return result;
}

beforeEach(() => {
  sent = [];
  toasts = [];
  answer = async () => ({ success: true, message: "ok", data: DETAIL });
});

describe("useUpdateTicketStatus", () => {
  test("sends only the status to the status endpoint and patches the cache up front", async () => {
    let release: () => void = () => undefined;
    answer = () =>
      new Promise((resolve) => {
        release = () => resolve({ success: true, message: "ok", data: DETAIL });
      });
    const queryClient = newCache();
    const pending = renderHook(queryClient, useUpdateTicketStatus).mutateAsync({
      boardId: "board-1",
      ticketId: "ticket-1",
      data: { status: "IN_PROGRESS" },
    });
    // Let onMutate cancel the queries and patch the cache.
    await new Promise((resolve) => setTimeout(resolve, 0));

    expect(cachedStatus(queryClient)).toBe("IN_PROGRESS");
    release();
    await pending;
    expect(sent).toEqual([{ route: "status", ticketId: "ticket-1", body: { status: "IN_PROGRESS" } }]);
    expect(toasts).toEqual([{ kind: "success", message: messages.updated }]);
  });

  test("a refused change rolls the cache back and names the rule", async () => {
    answer = () =>
      Promise.reject(new ApiError("refused", { status: 422, code: "KAZ_VAL_062" }));
    const queryClient = newCache();

    // Batched, so the settle-time resync stays out and only the rollback acts on the cache.
    await expect(
      renderHook(queryClient, useUpdateTicketStatus).mutateAsync({
        boardId: "board-1",
        ticketId: "ticket-1",
        data: { status: "IN_PROGRESS" },
        batched: true,
      })
    ).rejects.toThrow();

    expect(cachedStatus(queryClient)).toBe("TODO");
    expect(toasts).toEqual([{ kind: "error", message: messages.backlogStatusNotAllowed }]);
  });
});

describe("useUpdateTicket", () => {
  test("sends the full request built from the detail", async () => {
    const queryClient = newCache();
    const data = toTicketUpdateRequest(DETAIL, { title: "Fix the login form" });

    await renderHook(queryClient, useUpdateTicket).mutateAsync({
      boardId: "board-1",
      ticketId: "ticket-1",
      data,
    });

    expect(sent).toEqual([{ route: "update", ticketId: "ticket-1", body: data }]);
    expect((sent[0]?.body as TicketUpdateRequest).version).toBe(3);
  });

  test("a saved ticket's detail takes the answer, so the next save sends the raised version", async () => {
    answer = async () => ({
      success: true,
      message: "ok",
      data: { ...DETAIL, title: "Fix the login form", version: 4 },
    });
    const queryClient = newCache();

    // Batched, so the settle-time resync stays out and only the answer acts on the cache.
    await renderHook(queryClient, useUpdateTicket).mutateAsync({
      boardId: "board-1",
      ticketId: "ticket-1",
      data: toTicketUpdateRequest(DETAIL, { title: "Fix the login form" }),
      batched: true,
    });

    const cached = queryClient.getQueryData<ApiResponse<TicketDetailResponse>>(DETAIL_KEY)?.data;
    expect(cached?.version).toBe(4);
    if (cached === undefined) throw new Error("the detail left the cache");
    expect(toTicketUpdateRequest(cached, { title: "Fix the login page" }).version).toBe(4);
  });

  test("a ticket changed since it was read says so and reloads its detail", async () => {
    answer = () =>
      Promise.reject(new ApiError("changed", { status: 409, code: "KAZ_STA_043" }));
    const queryClient = newCache();

    await expect(
      renderHook(queryClient, useUpdateTicket).mutateAsync({
        boardId: "board-1",
        ticketId: "ticket-1",
        data: toTicketUpdateRequest(DETAIL, { status: "IN_PROGRESS" }),
        batched: true,
      })
    ).rejects.toThrow();

    expect(toasts).toEqual([{ kind: "error", message: messages.versionOutdated }]);
    expect(cachedStatus(queryClient)).toBe("TODO");
    expect(isStale(queryClient)).toBe(true);
  });

  test("another refusal does not reload the detail in a batched action", async () => {
    answer = () =>
      Promise.reject(new ApiError("refused", { status: 422, code: "KAZ_VAL_063" }));
    const queryClient = newCache();

    await expect(
      renderHook(queryClient, useUpdateTicket).mutateAsync({
        boardId: "board-1",
        ticketId: "ticket-1",
        data: toTicketUpdateRequest(DETAIL, { status: "DONE" }),
        batched: true,
      })
    ).rejects.toThrow();

    expect(toasts).toEqual([{ kind: "error", message: messages.incidentCloseRequiresRca }]);
    expect(isStale(queryClient)).toBe(false);
  });
});
