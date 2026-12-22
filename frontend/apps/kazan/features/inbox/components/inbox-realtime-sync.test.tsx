import { afterEach, beforeEach, describe, expect, spyOn, test } from "bun:test";
import { INBOX_KEYS } from "@oba/shared/features/inbox";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import {
  RealtimeContext,
  type RealtimeContextValue,
  type RealtimeFrameHandler,
} from "@/features/realtime/realtime-provider";
import { InboxRealtimeSync } from "./inbox-realtime-sync";

// The connection is a stand-in that keeps the handlers, so that a test can
// deliver a frame. The realtime hooks and the query cache are real.
const DESTINATION = "/user/queue/inbox";
const LOG_LINE = "[InboxRealtimeSync] unreadable signal; ignored";

let client: QueryClient;
let subscribed: string[];
let handlers: Map<string, RealtimeFrameHandler>;
let errorLog: ReturnType<typeof spyOn<Console, "error">>;

beforeEach(() => {
  client = new QueryClient();
  subscribed = [];
  handlers = new Map();
  errorLog = spyOn(console, "error").mockImplementation(() => undefined);
});

afterEach(async () => {
  await cleanup();
  client.clear();
  errorLog.mockRestore();
});

const subscribe: RealtimeContextValue["subscribe"] = (destination, handler) => {
  subscribed.push(destination);
  handlers.set(destination, handler);
  return () => {
    handlers.delete(destination);
  };
};

function tree(organizationId: string | null, resyncCount = 0) {
  const connection: RealtimeContextValue = {
    status: "connected",
    errorCode: null,
    resyncCount,
    organizationId,
    subscribe,
    publish: () => false,
    retry: () => undefined,
  };
  return (
    <QueryClientProvider client={client}>
      <RealtimeContext value={connection}>
        <InboxRealtimeSync />
      </RealtimeContext>
    </QueryClientProvider>
  );
}

/** Delivers a parsed frame body, as the provider does. */
function deliver(body: unknown): void {
  const handler = handlers.get(DESTINATION);
  if (!handler) throw new Error("Nothing is subscribed to the inbox queue");
  handler(body);
}

const seed = (organizationId: string, unreadCount: number) =>
  client.setQueryData(INBOX_KEYS.unreadCount(organizationId), { unreadCount });
const cached = (organizationId: string) =>
  client.getQueryData(INBOX_KEYS.unreadCount(organizationId));
const isInvalidated = (organizationId: string) =>
  client.getQueryState(INBOX_KEYS.unreadCount(organizationId))?.isInvalidated;

describe("the inbox signal", () => {
  test("is read from the member's own inbox queue", async () => {
    const screen = await renderLive(tree("org-a"));

    expect(subscribed).toEqual([DESTINATION]);
    expect(screen.text()).toBe("");
  });

  // Zero is what "Mark all as read" sends.
  test.each([3, 0])(
    "stores exactly a count of %d, without its type or a refetch",
    async (count) => {
      seed("org-a", 1);
      const invalidate = spyOn(client, "invalidateQueries");
      await renderLive(tree("org-a"));

      deliver({ type: "INBOX_UNREAD_CHANGED", unreadCount: count });

      expect(cached("org-a")).toStrictEqual({ unreadCount: count });
      expect(invalidate).not.toHaveBeenCalled();
      expect(errorLog).not.toHaveBeenCalled();
    }
  );

  test.each([
    ["another type", { type: "CHAT_UNREAD_CHANGED", unreadCount: 3 }],
    ["a negative count", { type: "INBOX_UNREAD_CHANGED", unreadCount: -1 }],
    ["a fractional count", { type: "INBOX_UNREAD_CHANGED", unreadCount: 1.5 }],
    ["no count", { type: "INBOX_UNREAD_CHANGED" }],
    ["a null body", null],
  ])("with %s changes nothing and is logged without its body", async (_name, body) => {
    seed("org-a", 1);
    await renderLive(tree("org-a"));
    const before = client.getQueryState(INBOX_KEYS.unreadCount("org-a"));

    deliver(body);

    expect(cached("org-a")).toStrictEqual({ unreadCount: 1 });
    expect(isInvalidated("org-a")).toBe(false);
    expect(client.getQueryState(INBOX_KEYS.unreadCount("org-a"))).toBe(before);
    // The whole line is compared, so neither the body nor the parse error is in it.
    expect(errorLog.mock.calls).toEqual([[LOG_LINE]]);
  });

  test("lands under the new organization after a switch", async () => {
    seed("org-a", 1);
    seed("org-b", 2);
    const screen = await renderLive(tree("org-a"));
    await screen.rerender(tree("org-b"));

    deliver({ type: "INBOX_UNREAD_CHANGED", unreadCount: 7 });

    expect(cached("org-a")).toStrictEqual({ unreadCount: 1 });
    expect(cached("org-b")).toStrictEqual({ unreadCount: 7 });
  });
});

describe("a resync", () => {
  test("invalidates only the count of this organization", async () => {
    const listKey = INBOX_KEYS.list("org-a", { page: 1, amount: 10 });
    seed("org-a", 1);
    seed("org-b", 2);
    client.setQueryData(listKey, { success: true, data: [] });
    const screen = await renderLive(tree("org-a", 1));

    await screen.rerender(tree("org-a", 2));

    expect(isInvalidated("org-a")).toBe(true);
    expect(isInvalidated("org-b")).toBe(false);
    expect(client.getQueryState(listKey)?.isInvalidated).toBe(false);
  });

  test("already counted at mount does nothing", async () => {
    seed("org-a", 1);

    await renderLive(tree("org-a", 4));

    expect(isInvalidated("org-a")).toBe(false);
  });
});

test("without an organization nothing is subscribed or invalidated", async () => {
  seed("org-a", 1);
  const invalidate = spyOn(client, "invalidateQueries");
  const screen = await renderLive(tree(null, 1));

  await screen.rerender(tree(null, 2));

  expect(subscribed).toEqual([]);
  expect(invalidate).not.toHaveBeenCalled();
  expect(isInvalidated("org-a")).toBe(false);
});
