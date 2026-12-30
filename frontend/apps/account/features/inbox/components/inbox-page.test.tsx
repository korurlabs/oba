import { afterAll, afterEach, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { QueryClientProvider, type QueryClient } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import type { InboxListFilters, InboxNotification } from "@oba/shared/features/inbox";
import sharedEn from "@oba/shared/locales/en";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { RuntimeConfigProvider } from "@oba/shared/providers/RuntimeConfigProvider";
import { cleanup, renderLive, type Handle, type Screen } from "@oba/shared/testing/live-render";
import { Locale } from "@oba/shared/types";
import accountEn from "../../../locales/en.json";

// Only the HTTP client and the session are stand-ins; the inbox hooks, the
// query cache, the rows, the URL state and the messages are real.
type Answer = { success: boolean; data?: unknown; pagination?: unknown };
type Config = { headers: Record<string, string>; params?: InboxListFilters };

let organizationId: string | null;
let requests: string[];
let urls: string[];
let opened: string[];
let countAnswer: () => Promise<Answer>;
let listAnswer: (filters: InboxListFilters) => Promise<Answer>;
let markAnswer: () => Promise<Answer>;

// Copies, not the namespaces: mock.module rewrites a loaded module in place.
const actualClient = { ...(await import("@oba/shared/api/client")) };
const actualAuth = { ...(await import("next-auth/react")) };

/** Records a request as its method, path, organization and parameters. */
function record(method: string, url: string, { headers, params }: Config) {
  const path = url.replace("/inbox/notifications", "") || "list";
  const sent = params ? ` ${JSON.stringify(params)}` : "";
  requests.push(`${method} ${path} ${headers["X-Organization-ID"]}${sent}`);
}
mock.module("@oba/shared/api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config: Config) => {
      record("GET", url, config);
      return { data: await (config.params ? listAnswer(config.params) : countAnswer()) };
    },
    put: async (url: string, _body: undefined, config: Config) => {
      record("PUT", url, config);
      return { data: await markAnswer() };
    },
  },
}));
mock.module("next-auth/react", () => ({
  ...actualAuth,
  useSession: () => ({
    status: "authenticated",
    data: { user: { defaultOrganizationId: organizationId } },
  }),
}));

afterAll(() => {
  mock.module("@oba/shared/api/client", () => actualClient);
  mock.module("next-auth/react", () => actualAuth);
});

const { INBOX_KEYS } = await import("@oba/shared/features/inbox");
const { InboxPage } = await import("./inbox-page");

const messages = { ...sharedEn, ...accountEn };
const t = messages.notifications;
const CONFIG = {
  apiBaseUrl: "https://api.example.test",
  baseUrl: "https://account.example.test",
  appUrls: {
    kazan: "https://kazan.example.test",
    skills: "https://skills.example.test",
    kalkan: "https://kalkan.example.test",
    otak: "https://otak.example.test",
    drive: "https://drive.example.test",
    chat: "https://chat.example.test",
    mail: "https://mail.example.test",
    ulak: "https://ulak.example.test",
    account: "https://account.example.test",
  },
  vaultUrl: "https://vault.example.test",
};
const ID = "11111111-1111-1111-1111-111111111111";
const OTHER_ID = "22222222-2222-2222-2222-222222222222";
const ROW_URL = "https://kazan.example.test/tickets/1";
const READ_AT = "2026-01-02T12:00:00Z";
const MARK = `PUT /${ID}/read org-1`;
const MARK_ALL = "PUT /read-all org-1";
const listRequest = (page: number, rest = "") =>
  `GET list org-1 {"page":${page},"amount":25${rest}}`;

function notification(overrides: Partial<InboxNotification> = {}): InboxNotification {
  return {
    id: ID,
    app: "KAZAN",
    kind: "TICKET_ASSIGNED",
    subject: "Fix the login",
    path: "/tickets/1",
    actor: { id: OTHER_ID, displayName: "Ada" },
    createdAt: READ_AT,
    readAt: null,
    ...overrides,
  };
}

const counted = (unreadCount: number) => async () => ({ success: true, data: { unreadCount } });
/** Answers every page with these rows, as one of `totalPages` pages. */
const listed =
  (rows: InboxNotification[], totalPages = 1) =>
  async ({ page }: InboxListFilters) => ({
    success: true,
    data: rows,
    pagination: { currentPage: page, totalPages, totalElements: totalPages * 25 },
  });
const never = () => new Promise<Answer>(() => {});

/** A refusal whose cause holds the request with the token, as the API client builds it. */
const refused = (status: number) => async (): Promise<Answer> => {
  const cause = { config: { headers: { Authorization: "Bearer secret-token" } } };
  throw new ApiError("The server refused.", { status, code: "INB_001", cause });
};

/** Holds the next marks until the returned function answers them with a count. */
function holdMark() {
  let release: (answer: Answer) => void = () => undefined;
  const answer = new Promise<Answer>((resolve) => {
    release = resolve;
  });
  markAnswer = () => answer;
  return (unreadCount: number) => release({ success: true, data: { unreadCount } });
}

let client: QueryClient;
let logged: ReturnType<typeof spyOn<Console, "error">>;

function tree(search = "") {
  return (
    <RuntimeConfigProvider config={CONFIG}>
      <NextIntlClientProvider
        locale={Locale.EN}
        messages={messages}
        timeZone="UTC"
        onError={(error) => {
          throw error;
        }}
      >
        <QueryClientProvider client={client}>
          <NuqsTestingAdapter
            hasMemory
            searchParams={search}
            onUrlUpdate={({ queryString }) => urls.push(queryString)}
          >
            <InboxPage />
          </NuqsTestingAdapter>
        </QueryClientProvider>
      </NextIntlClientProvider>
    </RuntimeConfigProvider>
  );
}

async function mount(search = ""): Promise<Screen> {
  const screen = await renderLive(tree(search));
  Object.assign(window, { location: { assign: (url: string) => opened.push(url) } });
  await screen.settle();
  return screen;
}

/** The only element of a query, so that a test never presses a wrong one. */
function only(handles: Handle[]): Handle {
  const [handle] = handles;
  if (!handle || handles.length > 1) throw new Error(`Expected one element, got ${handles.length}`);
  return handle;
}

const button = (screen: Screen, text: string) =>
  only(screen.byTag("button").filter((handle) => handle.text === text));
const markAll = (screen: Screen) => button(screen, messages.inbox.markAllRead);
const rowLink = (screen: Screen) => only(screen.byAttribute("href", ROW_URL));
const alerts = (screen: Screen) => screen.byAttribute("role", "alert");
const sent = (start: string) => requests.filter((request) => request.startsWith(start));

async function press(screen: Screen, handle: Handle, event?: Parameters<Handle["click"]>[0]) {
  await handle.click(event);
  await screen.settle();
}

async function refetch(screen: Screen, queryKey: readonly unknown[]) {
  await screen.act(() => client.refetchQueries({ queryKey }));
  await screen.settle();
}
const LIST_KEY = INBOX_KEYS.list("org-1", { page: 1, amount: 25 });
const COUNT_KEY = INBOX_KEYS.unreadCount("org-1");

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

beforeEach(() => {
  client = makeQueryClient();
  organizationId = "org-1";
  requests = [];
  urls = [];
  opened = [];
  countAnswer = counted(5);
  listAnswer = listed([notification()]);
  markAnswer = counted(4);
  logged = spyOn(console, "error").mockImplementation(() => undefined);
});

afterEach(async () => {
  await cleanup();
  client.clear();
  logged.mockRestore();
});

describe("the list", () => {
  test("asks for 25 rows of the organization and keeps the server's order", async () => {
    listAnswer = listed([
      notification({ subject: "Zebra" }),
      notification({ id: OTHER_ID, subject: "Apple", readAt: READ_AT }),
    ]);

    const screen = await mount();

    expect(sent("GET list")).toEqual([listRequest(1)]);
    const texts = screen.byTag("li").map((row) => row.text);
    expect(texts).toHaveLength(2);
    expect(texts[0]).toContain("Ada assigned Zebra to you");
    expect(texts[1]).toContain("Ada assigned Apple to you");
    expect(screen.byTag("nav")).toEqual([]);
    expect(logged).not.toHaveBeenCalled();
  });

  test("shows markup in a subject and an actor name as text", () => {
    const markup = "<img src=x onerror=alert(1)>";
    const row = notification({ subject: markup, actor: { id: OTHER_ID, displayName: markup } });
    client.setQueryData(LIST_KEY, { success: true, message: "", data: [row] });

    const html = renderToStaticMarkup(tree());

    expect(html).not.toContain("<img");
    expect(html.split("&lt;img src=x onerror=alert(1)&gt;")).toHaveLength(3);
  });

  test.each([
    { name: "an unknown app", unsafe: { app: "UNKNOWN" } },
    { name: "a path to another host", unsafe: { path: "//evil.example" } },
  ])("has no link for $name, and marks the unread row when pressed", async ({ unsafe }) => {
    listAnswer = listed([
      notification(unsafe),
      notification({ ...unsafe, id: OTHER_ID, readAt: READ_AT }),
    ]);
    const screen = await mount();

    expect(screen.byTag("li")).toHaveLength(2);
    expect(screen.byTag("a")).toEqual([]);
    const row = screen.byTag("button").filter((handle) => handle.text.includes("Fix the login"));
    await press(screen, only(row));

    expect(sent("PUT")).toEqual([MARK]);
    expect(opened).toEqual([]);
  });
});

describe("the filter and the pages", () => {
  test("Unread goes to the URL and drops the page, and All clears it", async () => {
    listAnswer = listed([notification()], 3);
    const screen = await mount("?page=2");

    await press(screen, button(screen, t.filter.unread));
    expect(urls).toEqual(["?unread=true"]);
    expect(sent("GET list")).toEqual([listRequest(2), listRequest(1, ',"unread":true')]);

    await press(screen, button(screen, t.filter.all));
    expect(urls).toEqual(["?unread=true", ""]);
    expect(sent("GET list")[2]).toBe(listRequest(1));
  });

  test.each([
    { search: "", active: t.filter.all },
    { search: "?unread=true", active: t.filter.unread },
  ])("pressing the active $active changes nothing", async ({ search, active }) => {
    const screen = await mount(search);
    expect(button(screen, active).attribute("aria-checked")).toBe("true");

    await press(screen, button(screen, active));

    expect(button(screen, active).attribute("aria-checked")).toBe("true");
    expect(urls).toEqual([]);
    expect(sent("GET list")).toHaveLength(1);
  });

  test("Next goes to the second page", async () => {
    listAnswer = listed([notification()], 3);
    const screen = await mount();
    expect(only(screen.byTag("nav")).text).toContain("Page 1 of 3 · 75 notifications");

    await press(screen, button(screen, t.pagination.next));

    expect(urls).toEqual(["?page=2"]);
    expect(sent("GET list")).toEqual([listRequest(1), listRequest(2)]);
    expect(only(screen.byTag("nav")).text).toContain("Page 2 of 3");
  });

  test("a page past the end moves once to the last page", async () => {
    listAnswer = (filters) => listed(filters.page === 3 ? [notification()] : [], 3)(filters);

    const screen = await mount("?page=9");
    await screen.settle();

    expect(urls).toEqual(["?page=3"]);
    expect(sent("GET list")).toEqual([listRequest(9), listRequest(3)]);
    expect(rowLink(screen).text).toContain("Fix the login");
  });

  test("a page of an empty inbox stays and shows the empty state", async () => {
    listAnswer = listed([], 0);

    const screen = await mount("?page=5");

    expect(urls).toEqual([]);
    expect(sent("GET list")).toEqual([listRequest(5)]);
    expect(screen.byText(t.empty.title)).not.toBeNull();
  });
});

describe("opening a notification", () => {
  test("sends the mark, then opens the link once", async () => {
    const release = holdMark();
    const screen = await mount();

    await press(screen, rowLink(screen));
    await press(screen, rowLink(screen));
    expect(sent("PUT")).toEqual([MARK]);
    expect(opened).toEqual([]);

    release(4);
    await screen.settle();
    expect(opened).toEqual([ROW_URL]);
  });

  test("opens the link when the mark fails", async () => {
    markAnswer = refused(500);
    const screen = await mount();

    await press(screen, rowLink(screen));

    expect(sent("PUT")).toEqual([MARK]);
    expect(opened).toEqual([ROW_URL]);
  });

  test("only marks on a click with Ctrl, which the browser opens itself", async () => {
    const preventDefault = mock(() => {});
    const screen = await mount();

    await press(screen, rowLink(screen), { ctrlKey: true, preventDefault });

    expect(sent("PUT")).toEqual([MARK]);
    expect(preventDefault).not.toHaveBeenCalled();
    expect(opened).toEqual([]);
  });

  test("leaves a read row a plain link", async () => {
    listAnswer = listed([notification({ readAt: READ_AT })]);

    const screen = await mount();

    expect(rowLink(screen).attribute("onClick")).toBeNull();
  });

  test("is cancelled by an organization switch", async () => {
    const release = holdMark();
    const screen = await mount();
    await press(screen, rowLink(screen));

    organizationId = "org-2";
    await screen.rerender(tree());
    await screen.settle();
    expect(sent("GET list org-2")).toHaveLength(1);
    release(4);
    await screen.settle();

    expect(sent("PUT")).toEqual([MARK]);
    expect(opened).toEqual([]);
  });
});

describe("mark all as read", () => {
  test("sends one request while pending and clears the cached count", async () => {
    const release = holdMark();
    const screen = await mount();
    expect(markAll(screen).attribute("aria-disabled")).toBe("false");

    await press(screen, markAll(screen));
    expect(markAll(screen).attribute("aria-disabled")).toBe("true");
    await press(screen, markAll(screen));
    expect(sent("PUT")).toEqual([MARK_ALL]);

    // The refetched count never arrives, so the cache can only follow the answer.
    countAnswer = never;
    listAnswer = listed([notification({ readAt: READ_AT })]);
    release(0);
    await screen.settle();
    expect(client.getQueryData<unknown>(COUNT_KEY)).toEqual({ unreadCount: 0 });
    expect(markAll(screen).attribute("aria-disabled")).toBe("true");
  });

  test("sends nothing when nothing is unread", async () => {
    countAnswer = counted(0);
    listAnswer = listed([notification({ readAt: READ_AT })]);
    const screen = await mount();

    expect(markAll(screen).attribute("aria-disabled")).toBe("true");
    await press(screen, markAll(screen));

    expect(sent("PUT")).toEqual([]);
  });

  test("is offered for a shown unread row that the polled count does not hold yet", async () => {
    countAnswer = counted(0);
    const screen = await mount();

    await press(screen, markAll(screen));

    expect(sent("PUT")).toEqual([MARK_ALL]);
  });
});

describe("the states", () => {
  test("says that the list is loading", async () => {
    listAnswer = never;

    const screen = await mount();

    expect(only(screen.byAttribute("aria-busy", "true")).text).toBe(messages.inbox.loading);
    expect(screen.byText(t.empty.title)).toBeNull();
  });

  test.each([
    { search: "", text: t.empty },
    { search: "?unread=true", text: t.emptyUnread },
  ])("an empty list at '$search' says '$text.title'", async ({ search, text }) => {
    listAnswer = listed([], 0);

    const screen = await mount(search);

    expect(screen.byText(text.title)).not.toBeNull();
    expect(screen.byText(text.description)).not.toBeNull();
    expect(screen.byAttribute("aria-busy", "true")).toEqual([]);
  });

  test("a failure logs neither the error nor its token, and a retry loads the rows", async () => {
    listAnswer = refused(500);
    const screen = await mount();

    expect(only(alerts(screen)).text).toContain(messages.errors.somethingWentWrong);
    expect(screen.byText(t.empty.title)).toBeNull();
    expect(logged).toHaveBeenCalledTimes(1);
    const values = valuesWithin(logged.mock.calls[0]);
    expect(values).toContain("The server refused.");
    expect(values.filter((value) => value instanceof Error)).toEqual([]);
    expect(values.filter((value) => String(value).includes("secret-token"))).toEqual([]);

    listAnswer = listed([notification()]);
    await press(screen, button(screen, messages.errors.tryAgain));
    expect(alerts(screen)).toEqual([]);
    expect(rowLink(screen).text).toContain("Fix the login");
  });

  test("a success without data is a failure, retried once at a time", async () => {
    listAnswer = async () => ({ success: true });
    const screen = await mount();

    expect(alerts(screen)).toHaveLength(1);
    expect(screen.byText(t.empty.title)).toBeNull();

    listAnswer = never;
    await press(screen, button(screen, messages.errors.tryAgain));
    await press(screen, button(screen, messages.errors.tryAgain));
    expect(sent("GET list")).toHaveLength(2);
  });

  test.each([
    { status: 500, rows: 1 },
    { status: 403, rows: 0 },
  ])("a $status on a refetch leaves $rows cached rows", async ({ status, rows }) => {
    const screen = await mount();
    expect(screen.byTag("li")).toHaveLength(1);

    listAnswer = refused(status);
    await refetch(screen, LIST_KEY);

    expect(alerts(screen)).toHaveLength(1);
    expect(screen.byTag("li")).toHaveLength(rows);
  });

  test("a 403 on the polled count hides the rows of a fresh list until a retry", async () => {
    const screen = await mount();

    countAnswer = refused(403);
    await refetch(screen, COUNT_KEY);

    expect(sent("GET list")).toHaveLength(1);
    expect(alerts(screen)).toHaveLength(1);
    expect(screen.byTag("li")).toEqual([]);
    expect(markAll(screen).attribute("aria-disabled")).toBe("true");
    await press(screen, markAll(screen));
    expect(sent("PUT")).toEqual([]);

    countAnswer = counted(5);
    await press(screen, button(screen, messages.errors.tryAgain));
    expect(alerts(screen)).toEqual([]);
    expect(screen.byTag("li")).toHaveLength(1);
  });

  test("without an organization says so, and sends and offers nothing", async () => {
    organizationId = null;

    const screen = await mount();

    expect(screen.byText(t.noOrganization.title)).not.toBeNull();
    expect(screen.byText(t.noOrganization.description)).not.toBeNull();
    expect(screen.byTag("button")).toEqual([]);
    expect(requests).toEqual([]);
  });
});
