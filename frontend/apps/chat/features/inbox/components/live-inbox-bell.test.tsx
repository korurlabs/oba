import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { INBOX_KEYS } from "@oba/shared/features/inbox";
import { OrganizationIdProvider } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import {
  RealtimeContext,
  type RealtimeContextValue,
  type RealtimeFrameHandler,
} from "@/features/realtime/realtime-provider";

// The connection keeps the handlers, so that a test can deliver a frame, and
// the bell is a stand-in that shows its organization. The realtime hooks and
// the query cache are real.
const DESTINATION = "/user/queue/inbox";

const actualAuth = { ...(await import("next-auth/react")) };
const actualInbox = { ...(await import("@oba/shared/features/inbox")) };

mock.module("next-auth/react", () => ({
  ...actualAuth,
  useSession: () => ({ data: null, status: "loading" }),
}));
mock.module("@oba/shared/features/inbox", () => ({
  ...actualInbox,
  InboxBell: ({ organizationId }: { organizationId: string | null }) => (
    <div data-bell={organizationId} />
  ),
}));

afterAll(() => {
  mock.module("next-auth/react", () => actualAuth);
  mock.module("@oba/shared/features/inbox", () => actualInbox);
});

const { LiveInboxBell } = await import("./live-inbox-bell");

let client: QueryClient;
let handlers: Map<string, RealtimeFrameHandler>;

beforeEach(() => {
  client = new QueryClient();
  handlers = new Map();
});

afterEach(async () => {
  await cleanup();
  client.clear();
});

function tree(connectedOrganizationId: string | null, resyncCount = 0) {
  const connection: RealtimeContextValue = {
    status: "connected",
    errorCode: null,
    resyncCount,
    organizationId: connectedOrganizationId,
    subscribe: (destination, handler) => {
      handlers.set(destination, handler);
      return () => handlers.delete(destination);
    },
    publish: () => false,
    retry: () => undefined,
  };
  return (
    <QueryClientProvider client={client}>
      <OrganizationIdProvider organizationId="org-a">
        <RealtimeContext value={connection}>
          <LiveInboxBell />
        </RealtimeContext>
      </OrganizationIdProvider>
    </QueryClientProvider>
  );
}

const countKey = INBOX_KEYS.unreadCount("org-a");

describe("LiveInboxBell", () => {
  test("shows the inbox of the organization in use, also while Chat is closed there", async () => {
    const screen = await renderLive(tree(null));

    expect(screen.byAttribute("data-bell", "org-a")).toHaveLength(1);
    expect(handlers.size).toBe(0);
  });

  test("stores the count of a signal for the bell", async () => {
    await renderLive(tree("org-a"));

    handlers.get(DESTINATION)?.({ type: "INBOX_UNREAD_CHANGED", unreadCount: 4 });

    expect(client.getQueryData(countKey)).toStrictEqual({ unreadCount: 4 });
  });

  test("reads the count again after a gap in the signals", async () => {
    client.setQueryData(countKey, { unreadCount: 1 });
    const screen = await renderLive(tree("org-a", 1));

    await screen.rerender(tree("org-a", 2));

    expect(client.getQueryState(countKey)?.isInvalidated).toBe(true);
  });
});
