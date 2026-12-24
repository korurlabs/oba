import { afterAll, afterEach, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { focusManager, QueryClientProvider, type QueryClient } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";

import { ApiError } from "../../../api/axios";
import en from "../../../locales/en.json";
import { makeQueryClient } from "../../../providers/query-client";
import { cleanup, renderLive, type Screen } from "../../../testing/live-render";
import { Locale } from "../../../types";
import { INBOX_KEYS } from "./query-keys";

// The API module and the toasts are recorders; the hooks, the query cache with
// the defaults of the apps and the messages are real.
type Answer = { success: boolean; data?: unknown };

let requests: string[];
let toasts: { kind: string; message: string }[];
let countAnswer: () => Promise<Answer>;
let listAnswer: () => Promise<Answer>;
let markAnswer: () => Promise<Answer>;

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  getInboxUnreadCount: (organizationId: string) => {
    requests.push(`count ${organizationId}`);
    return countAnswer();
  },
  listInboxNotifications: (organizationId: string) => {
    requests.push(`list ${organizationId}`);
    return listAnswer();
  },
  markInboxRead: (organizationId: string, notificationId: string) => {
    requests.push(`mark ${organizationId} ${notificationId}`);
    return markAnswer();
  },
  markAllInboxRead: (organizationId: string) => {
    requests.push(`mark-all ${organizationId}`);
    return markAnswer();
  },
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));

afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
});

const { useInboxNotifications, useInboxUnreadCount, useMarkAllInboxRead, useMarkInboxRead } =
  await import("./use-inbox");

const ID = "11111111-1111-1111-1111-111111111111";
const FILTERS = { page: 1, amount: 20 };

let client: QueryClient;
let count: ReturnType<typeof useInboxUnreadCount>;
let list: ReturnType<typeof useInboxNotifications>;
let markOne: ReturnType<typeof useMarkInboxRead>;
let markAll: ReturnType<typeof useMarkAllInboxRead>;

function keep(
  nextCount: typeof count,
  nextList: typeof list,
  nextMarkOne: typeof markOne,
  nextMarkAll: typeof markAll
) {
  count = nextCount;
  list = nextList;
  markOne = nextMarkOne;
  markAll = nextMarkAll;
}

function Probe({ organizationId }: { organizationId: string }) {
  const unread = useInboxUnreadCount(organizationId);
  keep(
    unread,
    useInboxNotifications(organizationId, FILTERS),
    useMarkInboxRead(),
    useMarkAllInboxRead()
  );
  // A query re-renders its reader only for the properties read while rendering.
  return <p>{JSON.stringify([unread.data, unread.isError])}</p>;
}

function tree(organizationId: string) {
  return (
    <NextIntlClientProvider locale={Locale.EN} messages={en} timeZone="UTC">
      <QueryClientProvider client={client}>
        <Probe organizationId={organizationId} />
      </QueryClientProvider>
    </NextIntlClientProvider>
  );
}

async function mount(organizationId = "org-a"): Promise<Screen> {
  const screen = await renderLive(tree(organizationId));
  await screen.settle();
  return screen;
}

/** An answer the test releases when it chooses, to look at what happens before it. */
function held() {
  let release: (answer: Answer) => void = () => undefined;
  const promise = new Promise<Answer>((resolve) => {
    release = resolve;
  });
  return { answer: () => promise, release };
}

function counted(unreadCount: number): () => Promise<Answer> {
  return async () => ({ success: true, data: { unreadCount } });
}

const countOf = (organizationId: string) =>
  client.getQueryData<unknown>(INBOX_KEYS.unreadCount(organizationId));

const mutations = [
  {
    name: "mark-one",
    run: () => markOne.mutateAsync({ organizationId: "org-a", notificationId: ID }),
    request: `mark org-a ${ID}`,
    message: en.inbox.errors.markRead,
  },
  {
    name: "mark-all",
    run: () => markAll.mutateAsync({ organizationId: "org-a" }),
    request: "mark-all org-a",
    message: en.inbox.errors.markAllRead,
  },
];

/**
 * Starts a mutation without waiting for it, so that a mutation that never
 * settles fails an assertion instead of running into the test's time limit.
 */
async function start(screen: Screen, run: () => Promise<unknown>) {
  const outcome: { settled: boolean; error?: unknown } = { settled: false };
  await screen.act(() => {
    run().then(
      () => {
        outcome.settled = true;
      },
      (error: unknown) => {
        outcome.settled = true;
        outcome.error = error;
      }
    );
  });
  await screen.settle();
  return outcome;
}

beforeEach(() => {
  client = makeQueryClient();
  requests = [];
  toasts = [];
  countAnswer = counted(5);
  listAnswer = async () => ({ success: true, data: [] });
  markAnswer = counted(4);
});

afterEach(async () => {
  focusManager.setFocused(undefined);
  await cleanup();
  client.clear();
});

describe("useInboxUnreadCount", () => {
  test("holds the unwrapped count and polls every minute, not in the background", async () => {
    await mount();

    expect(count.data).toEqual({ unreadCount: 5 });
    const query = client.getQueryCache().find({ queryKey: INBOX_KEYS.unreadCount("org-a") });
    expect(query?.observers[0]?.options).toMatchObject({
      refetchInterval: 60_000,
      refetchIntervalInBackground: false,
    });
  });

  test("refetches a count that is still fresh when the window regains focus", async () => {
    const screen = await mount();
    expect(count.isStale).toBe(false);
    requests = [];
    countAnswer = counted(8);

    await screen.act(() => focusManager.setFocused(false));
    await screen.act(() => focusManager.setFocused(true));
    await screen.settle();

    expect(requests).toEqual(["count org-a"]);
    expect(count.data).toEqual({ unreadCount: 8 });
  });

  test("is an error, not a count of zero, when the answer holds no data", async () => {
    countAnswer = async () => ({ success: true });

    await mount();

    expect(count.isError).toBe(true);
    expect(count.data).toBeUndefined();
  });

  test("sends no request without an organization, and neither does the list", async () => {
    await mount("");

    expect(requests).toEqual([]);
    expect(count.fetchStatus).toBe("idle");
    expect(list.fetchStatus).toBe("idle");
  });
});

describe("useInboxNotifications", () => {
  test("holds the whole answer under the organization and the filters", async () => {
    const answer = { success: true, data: [], pagination: { totalElements: 0 } };
    listAnswer = async () => answer;

    await mount();

    expect(client.getQueryData<unknown>(INBOX_KEYS.list("org-a", FILTERS))).toEqual(answer);
  });
});

describe.each(mutations)("$name", ({ run, request, message }) => {
  test("writes the returned count, then refetches the count and the list", async () => {
    const screen = await mount();
    const nextCount = held();
    countAnswer = nextCount.answer;
    requests = [];

    await start(screen, run);

    expect(countOf("org-a")).toEqual({ unreadCount: 4 });
    expect(requests).toEqual([request, "count org-a", "list org-a"]);
    expect(toasts).toEqual([]);

    nextCount.release({ success: true, data: { unreadCount: 3 } });
    await screen.settle();
    expect(countOf("org-a")).toEqual({ unreadCount: 3 });
  });

  test("settles while the refetch is still pending", async () => {
    const screen = await mount();
    const nextCount = held();
    const nextList = held();
    countAnswer = nextCount.answer;
    listAnswer = nextList.answer;

    const outcome = await start(screen, run);

    expect(client.isFetching({ queryKey: INBOX_KEYS.all })).toBe(2);
    expect(outcome).toEqual({ settled: true });

    nextCount.release({ success: true, data: { unreadCount: 4 } });
    nextList.release({ success: true, data: [] });
    await screen.settle();
  });

  test("keeps the cached count for an answer without data, and still refreshes", async () => {
    const screen = await mount();
    markAnswer = async () => ({ success: true });
    const nextCount = held();
    countAnswer = nextCount.answer;
    requests = [];

    const outcome = await start(screen, run);

    expect(outcome).toEqual({ settled: true });
    expect(countOf("org-a")).toEqual({ unreadCount: 5 });
    expect(requests).toEqual([request, "count org-a", "list org-a"]);
    expect(toasts).toEqual([]);

    nextCount.release({ success: true, data: { unreadCount: 4 } });
    await screen.settle();
  });

  test("writes to the organization of the call after a switch", async () => {
    const screen = await mount();
    const marked = held();
    markAnswer = marked.answer;
    await start(screen, run);

    countAnswer = counted(9);
    await screen.rerender(tree("org-b"));
    await screen.settle();
    // Nothing reads the first organization now, so its count is not refetched
    // and stays as the mutation wrote it.
    marked.release({ success: true, data: { unreadCount: 2 } });
    await screen.settle();

    expect(countOf("org-a")).toEqual({ unreadCount: 2 });
    expect(countOf("org-b")).toEqual({ unreadCount: 9 });
  });

  test("toasts its own message on a failure, leaves the cache and logs no error object", async () => {
    const cause = { config: { headers: { Authorization: "Bearer secret-token" } } };
    const error = new ApiError("The server refused.", { status: 403, code: "INB_001", cause });
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    try {
      const screen = await mount();
      const cached = client.getQueryData<unknown>(INBOX_KEYS.list("org-a", FILTERS));
      markAnswer = () => Promise.reject(error);
      requests = [];

      const outcome = await start(screen, run);

      expect(outcome).toEqual({ settled: true, error });
      expect(toasts).toEqual([{ kind: "error", message }]);
      expect(requests).toEqual([request]);
      expect(countOf("org-a")).toEqual({ unreadCount: 5 });
      expect(client.getQueryData<unknown>(INBOX_KEYS.list("org-a", FILTERS))).toBe(cached);

      expect(log.mock.calls).toHaveLength(1);
      const logged = valuesWithin(log.mock.calls[0]);
      expect(logged).toEqual(expect.arrayContaining(["The server refused.", 403, "INB_001"]));
      expect(logged.filter((value) => value instanceof Error || value === cause)).toEqual([]);
      expect(logged.filter((value) => String(value).includes("secret-token"))).toEqual([]);
    } finally {
      log.mockRestore();
    }
  });
});

/** A value and everything reachable from it, including properties that do not enumerate. */
function valuesWithin(value: unknown, seen = new Set<unknown>()): unknown[] {
  if (seen.has(value)) return [];
  seen.add(value);
  if (typeof value !== "object" || value === null) return [value];
  const held = Object.getOwnPropertyNames(value).map(
    (name) => (value as Record<string, unknown>)[name]
  );
  return [value, ...held.flatMap((entry) => valuesWithin(entry, seen))];
}
