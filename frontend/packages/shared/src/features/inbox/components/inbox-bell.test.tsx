import { afterAll, afterEach, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { QueryClientProvider, type QueryClient } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { cloneElement, createContext, useContext, useState, type ReactElement } from "react";

import { ApiError } from "../../../api/axios";
import en from "../../../locales/en.json";
import { makeQueryClient } from "../../../providers/query-client";
import { RuntimeConfigProvider } from "../../../providers/RuntimeConfigProvider";
import { cleanup, renderLive, type Handle, type Screen } from "../../../testing/live-render";
import { Locale } from "../../../types";
import { INBOX_KEYS } from "../hooks/query-keys";
import type { InboxListFilters, InboxNotification } from "../schemas";

// The API module, the toasts and the navigation are recorders; the hooks, the
// query cache with the defaults of the apps and the messages are real.
type Answer = { success: boolean; data?: unknown };
type Answering = () => Promise<Answer>;

let requests: string[];
let toasts: string[];
let opened: string[];
let countAnswer: Answering;
let listAnswer: Answering;
let markAnswer: Answering;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so
// restoring a namespace would leave the mocks to the files that run later.
const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };
const actualPopover = { ...(await import("@oba/ui/components/popover")) };
const actualOpen = { ...(await import("../lib/open-in-same-tab")) };

const record = (request: string, answer: Promise<Answer>) => {
  requests.push(request);
  return answer;
};
mock.module("../api", () => ({
  ...actualApi,
  getInboxUnreadCount: (id: string) => record(`count ${id}`, countAnswer()),
  listInboxNotifications: (id: string, { page, amount }: InboxListFilters) =>
    record(`list ${id} page ${page} amount ${amount}`, listAnswer()),
  markInboxRead: (id: string, row: string) => record(`mark ${id} ${row}`, markAnswer()),
  markAllInboxRead: (id: string) => record(`mark-all ${id}`, markAnswer()),
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { error: (message: string) => toasts.push(message) },
}));
mock.module("../lib/open-in-same-tab", () => ({
  openInSameTab: (url: string) => opened.push(url),
}));

// The real popover needs a portal and measurements. This one keeps what the
// bell relies on: the content is mounted only while the popover is open.
const PopoverState = createContext({ isOpen: false, toggle: () => {} });
type ContentProps = React.ComponentProps<typeof actualPopover.PopoverContent>;

function StubPopover({ children }: { children: React.ReactNode }) {
  const [isOpen, setIsOpen] = useState(false);
  const toggle = () => setIsOpen((previous) => !previous);
  return <PopoverState value={{ isOpen, toggle }}>{children}</PopoverState>;
}
function StubTrigger({ children }: { children: ReactElement<{ onClick: () => void }> }) {
  return cloneElement(children, { onClick: useContext(PopoverState).toggle });
}
function StubContent({ children, "aria-labelledby": labelledBy }: ContentProps) {
  if (!useContext(PopoverState).isOpen) return null;
  return (
    <section role="dialog" aria-labelledby={labelledBy}>
      {children}
    </section>
  );
}
mock.module("@oba/ui/components/popover", () => ({
  ...actualPopover,
  Popover: StubPopover,
  PopoverTrigger: StubTrigger,
  PopoverContent: StubContent,
}));

afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
  mock.module("@oba/ui/components/popover", () => actualPopover);
  mock.module("../lib/open-in-same-tab", () => actualOpen);
});

const { InboxBell } = await import("./inbox-bell");

const t = en.inbox;
const CONFIG = {
  apiBaseUrl: "https://api.example.test",
  baseUrl: "https://kazan.example.test",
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
const LIST_REQUEST = "list org-a page 1 amount 10";
const ROW_URL = "https://kazan.example.test/tickets/1";
const READ_AT = "2026-01-02T12:00:00Z";
const minutesFromNow = (minutes: number) => new Date(Date.now() + minutes * 60_000).toISOString();

function notification(overrides: Partial<InboxNotification> = {}): InboxNotification {
  return {
    id: "n1",
    app: "KAZAN",
    kind: "TICKET_ASSIGNED",
    subject: "Fix the login",
    path: "/tickets/1",
    actor: { id: "u1", displayName: "Ada" },
    createdAt: minutesFromNow(-5),
    readAt: null,
    ...overrides,
  };
}

const counted = (unreadCount: number) => async () => ({ success: true, data: { unreadCount } });
const listed =
  (...rows: InboxNotification[]) =>
  async () => ({ success: true, data: rows });
const never = () => new Promise<Answer>(() => {});

/** A refusal whose cause holds the request with the token, as the API client builds it. */
function refused(status: number) {
  const cause = { config: { headers: { Authorization: "Bearer secret-token" } } };
  return () =>
    Promise.reject(new ApiError("The server refused.", { status, code: "INB_001", cause }));
}
/** All that a log line may hold of such a refusal. */
const safeParts = (status: number) => ({ message: "The server refused.", status, code: "INB_001" });

/** An answer the test releases when it chooses, to look at what happens before it. */
function held() {
  let release: (answer: Answer) => void = () => undefined;
  const promise = new Promise<Answer>((resolve) => {
    release = resolve;
  });
  return { answer: () => promise, release };
}

/** Holds the next marks until the returned function answers them with a count. */
function holdMark() {
  const marked = held();
  markAnswer = marked.answer;
  return (unreadCount: number) => marked.release({ success: true, data: { unreadCount } });
}

let client: QueryClient;
let restoreLog: (() => void) | undefined;

/** Records the error log of a test that expects failures; `afterEach` restores it. */
function recordLog() {
  const log = spyOn(console, "error").mockImplementation(() => undefined);
  restoreLog = () => log.mockRestore();
  return log.mock.calls;
}

function tree(organizationId: string | null) {
  return (
    <RuntimeConfigProvider config={CONFIG}>
      <NextIntlClientProvider locale={Locale.EN} messages={en} timeZone="UTC">
        <QueryClientProvider client={client}>
          <InboxBell organizationId={organizationId} />
        </QueryClientProvider>
      </NextIntlClientProvider>
    </RuntimeConfigProvider>
  );
}

async function mount(organizationId: string | null = "org-a"): Promise<Screen> {
  const screen = await renderLive(tree(organizationId));
  await screen.settle();
  return screen;
}

/** The only element of a query, so that a test never presses a wrong one. */
function only(handles: Handle[]): Handle {
  const [handle] = handles;
  if (!handle || handles.length > 1) {
    throw new Error(`Expected one element, found ${handles.length}`);
  }
  return handle;
}

const bell = (screen: Screen) => only(screen.byAttribute("title", t.title));
const button = (screen: Screen, text: string) =>
  only(screen.byTag("button").filter((handle) => handle.text === text));
const rowLink = (screen: Screen) => only(screen.byAttribute("href", ROW_URL));
const isOpen = (screen: Screen) => screen.byAttribute("role", "dialog").length === 1;
const marks = () => requests.filter((request) => request.startsWith("mark"));

async function press(screen: Screen, handle: Handle) {
  await handle.click();
  await screen.settle();
}
const toggle = (screen: Screen) => press(screen, bell(screen));

async function mountOpen(): Promise<Screen> {
  const screen = await mount();
  await toggle(screen);
  return screen;
}

async function refetchCount(screen: Screen) {
  await screen.act(() => client.refetchQueries({ queryKey: INBOX_KEYS.unreadCount("org-a") }));
  await screen.settle();
}

const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

beforeEach(() => {
  client = makeQueryClient();
  requests = [];
  toasts = [];
  opened = [];
  countAnswer = counted(5);
  listAnswer = listed(notification());
  markAnswer = counted(4);
});

afterEach(async () => {
  await cleanup();
  client.clear();
  restoreLog?.();
  restoreLog = undefined;
});

describe("the badge", () => {
  test.each([
    { count: 0, badge: "", name: "Notifications" },
    { count: 5, badge: "5", name: "Notifications, 5 unread" },
    { count: 99, badge: "99", name: "Notifications, 99 unread" },
    { count: 100, badge: "99+", name: "Notifications, 100 unread" },
  ])("shows '$badge' for $count and names the exact count", async ({ count, badge, name }) => {
    countAnswer = counted(count);

    const screen = await mount();

    expect(bell(screen).text).toBe(badge);
    expect(bell(screen).attribute("aria-label")).toBe(name);
  });

  test.each([null, ""])("renders and sends nothing for the organization %p", async (id) => {
    const screen = await mount(id);

    expect(screen.byTag("button")).toEqual([]);
    expect(screen.text()).toBe("");
    expect(requests).toEqual([]);
  });

  test("is hidden when no count ever loads, logged once, and the bell still opens", async () => {
    const logged = recordLog();
    countAnswer = refused(500);

    const screen = await mountOpen();
    await refetchCount(screen);

    expect(requests.filter((request) => request === "count org-a")).toHaveLength(2);
    expect(logged).toHaveLength(1);
    expect(bell(screen).text).toBe("");
    expect(bell(screen).attribute("aria-label")).toBe(t.title);
    expect(rowLink(screen).text).toContain("Fix the login");
  });

  test("hides an older count after a failure, and logs an outage once without the error", async () => {
    const logged = recordLog();
    const line = ["[InboxBell] loading the unread count failed:", safeParts(500)];
    const screen = await mount();
    expect(bell(screen).text).toBe("5");

    countAnswer = refused(500);
    await refetchCount(screen);
    await refetchCount(screen);

    expect(bell(screen).text).toBe("");
    expect(bell(screen).attribute("aria-label")).toBe(t.title);
    expect(logged).toStrictEqual([line]);

    countAnswer = counted(6);
    await refetchCount(screen);
    expect(bell(screen).text).toBe("6");

    countAnswer = refused(500);
    await refetchCount(screen);
    expect(logged).toStrictEqual([line, line]);
  });
});

describe("the rows", () => {
  test("show the text, the time and the unread state in a popover named by its heading", async () => {
    const first = notification();
    listAnswer = listed(
      first,
      notification({ id: "n2", readAt: READ_AT, actor: null, createdAt: minutesFromNow(2) })
    );

    const screen = await mountOpen();

    expect(screen.byTag("li").map((row) => row.text)).toEqual([
      "UnreadAda assigned Fix the login to you5 minutes ago",
      "Someone assigned Fix the login to younow",
    ]);
    expect(screen.byTag("time")[0]?.attribute("dateTime")).toBe(first.createdAt);
    const dialog = only(screen.byAttribute("role", "dialog"));
    expect(only(screen.byTag("h2")).text).toBe(t.title);
    expect(dialog.attribute("aria-labelledby")).toBe(only(screen.byTag("h2")).attribute("id"));
  });

  test("are requested ten at a time on every open, with the cached ones shown meanwhile", async () => {
    const screen = await mount();
    expect(requests).toEqual(["count org-a"]);
    await toggle(screen);
    await toggle(screen);
    expect(isOpen(screen)).toBe(false);

    const next = held();
    listAnswer = next.answer;
    await toggle(screen);

    expect(requests).toEqual(["count org-a", LIST_REQUEST, LIST_REQUEST]);
    expect(screen.text()).toContain("Fix the login");

    next.release({ success: true, data: [notification({ subject: "Newer" })] });
    await screen.settle();
    expect(screen.text()).toContain("Newer");
    expect(screen.text()).not.toContain("Fix the login");
  });

  test("name the full date and time on the relative time", async () => {
    listAnswer = listed(notification({ createdAt: READ_AT }));

    const screen = await mountOpen();

    // The order of the parts follows the region of the browser, so none is assumed.
    const title = only(screen.byTag("time")).attribute("title");
    expect(title).toContain("Jan");
    expect(title).toContain("2026");
    expect(title).toContain("12:00");
  });

  test("show markup and placeholders in a subject literally", async () => {
    listAnswer = listed(notification({ subject: "<b>x</b> {y}" }));

    const screen = await mountOpen();

    expect(rowLink(screen).text).toContain("Ada assigned <b>x</b> {y} to you");
    expect(screen.byTag("b")).toEqual([]);
  });

  test("are no link for an unsafe path: unread a button that marks it read, read plain text", async () => {
    listAnswer = listed(
      notification({ path: "//evil.example" }),
      notification({ id: "n2", path: "//evil.example", readAt: READ_AT })
    );
    const screen = await mountOpen();

    expect(screen.byTag("a").map((link) => link.text)).toEqual([t.viewAll]);
    await press(
      screen,
      only(screen.byTag("button").filter((handle) => handle.text.includes("Fix the login")))
    );

    expect(marks()).toEqual(["mark org-a n1"]);
    expect(opened).toEqual([]);
  });
});

describe("opening a notification", () => {
  test("marks it read first and navigates once that settles", async () => {
    const release = holdMark();
    const preventDefault = mock(() => {});
    const screen = await mountOpen();

    await rowLink(screen).click({ preventDefault });
    await screen.settle();
    expect(preventDefault).toHaveBeenCalledTimes(1);
    expect(marks()).toEqual(["mark org-a n1"]);
    expect(opened).toEqual([]);

    release(4);
    await screen.settle();
    expect(opened).toEqual([ROW_URL]);
  });

  test("toasts a failed mark and navigates all the same", async () => {
    recordLog();
    markAnswer = refused(500);
    const screen = await mountOpen();

    await press(screen, rowLink(screen));

    expect(toasts).toEqual([t.errors.markRead]);
    expect(opened).toEqual([ROW_URL]);
  });

  test("navigates after about a second when the mark never settles", async () => {
    markAnswer = never;
    const screen = await mountOpen();

    await press(screen, rowLink(screen));
    await screen.act(() => sleep(500));
    expect(opened).toEqual([]);

    await screen.act(() => sleep(700));
    expect(opened).toEqual([ROW_URL]);
  });

  test("ignores a second click before and after the mark settles, then opens rows again", async () => {
    const release = holdMark();
    const screen = await mountOpen();

    await press(screen, rowLink(screen));
    await press(screen, rowLink(screen));
    release(4);
    await screen.settle();
    await press(screen, rowLink(screen));
    expect(marks()).toEqual(["mark org-a n1"]);
    expect(opened).toEqual([ROW_URL]);

    await screen.act(() => sleep(1_100));
    await press(screen, rowLink(screen));
    expect(marks()).toEqual(["mark org-a n1", "mark org-a n1"]);
    expect(opened).toEqual([ROW_URL, ROW_URL]);
  });

  test("keeps to the first clicked row while it is opening", async () => {
    listAnswer = listed(notification(), notification({ id: "n2", path: "/tickets/2" }));
    const release = holdMark();
    const screen = await mountOpen();

    await press(screen, rowLink(screen));
    const otherUrl = "https://kazan.example.test/tickets/2";
    await press(screen, only(screen.byAttribute("href", otherUrl)));
    release(4);
    await screen.settle();

    expect(marks()).toEqual(["mark org-a n1"]);
    expect(opened).toEqual([ROW_URL]);
  });

  test("continues when the popover is closed meanwhile", async () => {
    const release = holdMark();
    const screen = await mountOpen();

    await press(screen, rowLink(screen));
    await toggle(screen);
    expect(isOpen(screen)).toBe(false);
    release(4);
    await screen.settle();

    expect(opened).toEqual([ROW_URL]);
  });

  test("is cancelled by an organization switch", async () => {
    const release = holdMark();
    const screen = await mountOpen();

    await press(screen, rowLink(screen));
    await screen.rerender(tree("org-b"));
    release(4);
    await screen.act(() => sleep(1_100));

    expect(marks()).toEqual(["mark org-a n1"]);
    expect(opened).toEqual([]);
  });

  test.each([
    { name: "meta", event: { metaKey: true }, sent: 1 },
    { name: "ctrl", event: { ctrlKey: true }, sent: 1 },
    { name: "shift", event: { shiftKey: true }, sent: 1 },
    { name: "alt", event: { altKey: true }, sent: 1 },
    { name: "middle", event: { button: 1 }, sent: 1 },
    { name: "right", event: { button: 2 }, sent: 0 },
  ])("leaves a $name click to the browser", async ({ event, sent }) => {
    const preventDefault = mock(() => {});
    const screen = await mountOpen();

    await rowLink(screen).click({ ...event, preventDefault });
    await screen.settle();

    expect(marks()).toHaveLength(sent);
    expect(preventDefault).not.toHaveBeenCalled();
    expect(opened).toEqual([]);
  });

  test("leaves a read row an ordinary link", async () => {
    listAnswer = listed(notification({ readAt: READ_AT }));

    const screen = await mountOpen();

    expect(rowLink(screen).attribute("onClick")).toBeNull();
    expect(rowLink(screen).attribute("onAuxClick")).toBeNull();
  });
});

describe("the states of the list", () => {
  test("says that it is loading, then that there is nothing", async () => {
    const first = held();
    listAnswer = first.answer;
    const screen = await mountOpen();

    expect(only(screen.byAttribute("role", "status")).text).toBe(t.loading);
    expect(screen.byText(t.empty)).toBeNull();

    first.release({ success: true, data: [] });
    await screen.settle();
    expect(screen.byAttribute("role", "status")).toEqual([]);
    expect(screen.byText(t.empty)).not.toBeNull();
    expect(screen.byAttribute("role", "alert")).toEqual([]);
  });

  test("shows a failure, logs only its safe parts and loads again on a retry", async () => {
    const logged = recordLog();
    listAnswer = refused(500);
    const screen = await mountOpen();

    expect(only(screen.byAttribute("role", "alert")).text).toBe(t.loadError + t.retry);
    expect(screen.byText(t.empty)).toBeNull();
    expect(logged).toStrictEqual([
      ["[InboxPanel] loading the notifications failed:", safeParts(500)],
    ]);

    const viewAll = only(screen.byTag("a"));
    expect(viewAll.text).toBe(t.viewAll);
    expect(viewAll.attribute("href")).toBe("https://account.example.test/notifications");

    const retried = held();
    listAnswer = retried.answer;
    await press(screen, button(screen, t.retry));
    expect(only(screen.byAttribute("role", "status")).text).toBe(t.loading);
    // The browser gives the focus to the page when the pressed button disappears.
    Object.assign(document, { activeElement: document.body });
    retried.release({ success: true, data: [notification()] });
    await screen.settle();

    expect(screen.byAttribute("role", "alert")).toEqual([]);
    expect(rowLink(screen).text).toContain("Fix the login");
    expect(only(screen.byAttribute("tabIndex", "-1")).focused()).toBe(true);
  });

  test("treats an answer without data as a failure, and retries once at a time", async () => {
    const logged = recordLog();
    listAnswer = async () => ({ success: true });
    const screen = await mountOpen();

    expect(only(screen.byAttribute("role", "alert")).text).toContain(t.loadError);
    expect(screen.byText(t.empty)).toBeNull();
    const message = "The notification list answer holds no data";
    expect(logged).toStrictEqual([
      [
        "[InboxPanel] loading the notifications failed:",
        { message, status: undefined, code: undefined },
      ],
    ]);

    listAnswer = never;
    await press(screen, button(screen, t.retry));
    expect(button(screen, t.retry).attribute("aria-disabled")).toBe("true");
    await press(screen, button(screen, t.retry));
    expect(requests.filter((request) => request === LIST_REQUEST)).toHaveLength(2);
  });

  test.each([
    { status: 500, rows: 1 },
    { status: 401, rows: 0 },
    { status: 403, rows: 0 },
  ])("keeps $rows cached rows after a $status", async ({ status, rows }) => {
    recordLog();
    const screen = await mountOpen();
    await toggle(screen);

    listAnswer = refused(status);
    await toggle(screen);

    expect(only(screen.byAttribute("role", "alert")).text).toContain(t.loadError);
    expect(screen.byTag("li")).toHaveLength(rows);
    expect(screen.byText(t.empty)).toBeNull();
  });
});

describe("mark all as read", () => {
  test.each([
    { name: "nothing unread", count: 0, readAt: READ_AT, shown: false },
    { name: "an unread row", count: 0, readAt: null, shown: true },
    { name: "an unread count", count: 3, readAt: READ_AT, shown: true },
  ])("with $name is shown: $shown", async ({ count, readAt, shown }) => {
    countAnswer = counted(count);
    listAnswer = listed(notification({ readAt }));

    const screen = await mountOpen();

    expect(screen.byText(t.markAllRead) !== null).toBe(shown);
  });

  test("sends one request while pending, also after reopening, and shows the returned count", async () => {
    const release = holdMark();
    const screen = await mountOpen();

    await press(screen, button(screen, t.markAllRead));
    expect(button(screen, t.markAllRead).attribute("aria-disabled")).toBe("true");
    await press(screen, button(screen, t.markAllRead));
    await toggle(screen);
    await toggle(screen);
    expect(button(screen, t.markAllRead).attribute("aria-disabled")).toBe("true");
    await press(screen, button(screen, t.markAllRead));
    expect(marks()).toEqual(["mark-all org-a"]);

    // The refetched count never arrives, so the badge can only follow the answer.
    countAnswer = never;
    listAnswer = listed(notification({ readAt: READ_AT }));
    requests = [];
    release(2);
    await screen.settle();

    expect(bell(screen).text).toBe("2");
    expect(requests).toContain(LIST_REQUEST);
    expect(only(screen.byTag("li")).text).not.toContain(t.unread);
    expect(button(screen, t.markAllRead).attribute("aria-disabled")).toBe("false");
  });

  test("toasts a failure and leaves the rows and the badge", async () => {
    recordLog();
    markAnswer = refused(500);
    const screen = await mountOpen();

    await press(screen, button(screen, t.markAllRead));

    expect(toasts).toEqual([t.errors.markAllRead]);
    expect(bell(screen).text).toBe("5");
    expect(only(screen.byTag("li")).text).toContain(t.unread);
  });
});

test("an organization switch closes the popover and shows only the new organization", async () => {
  const nextCount = held();
  const screen = await mountOpen();
  expect(isOpen(screen)).toBe(true);

  countAnswer = nextCount.answer;
  listAnswer = listed(notification({ id: "n2", subject: "Other work" }));
  requests = [];
  await screen.rerender(tree("org-b"));
  await screen.settle();
  expect(isOpen(screen)).toBe(false);
  expect(bell(screen).text).toBe("");

  nextCount.release({ success: true, data: { unreadCount: 7 } });
  await screen.settle();
  await toggle(screen);
  expect(bell(screen).text).toBe("7");
  expect(only(screen.byTag("li")).text).toContain("Other work");
  expect(requests).toEqual(["count org-b", "list org-b page 1 amount 10"]);
});
