import {
  afterAll,
  afterEach,
  beforeEach,
  expect,
  mock,
  setSystemTime,
  spyOn,
  test,
} from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { createContext, useContext, type ReactNode } from "react";

import sharedMessages from "@oba/shared/locales/en";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { SkillsApiError } from "@/lib/api/errors";
import { hasRole, type OrganizationRole } from "@/lib/identity/schemas";
import appMessages from "@/locales/en.json";

import type { DutyAction } from "../hooks/use-duties";
import type { DutyDetailResponse, DutyStatus } from "../schemas";

let role: OrganizationRole;
type Sent = { action: DutyAction; duty: DutyDetailResponse };
/** Every request sent, in order, each answered by the test. */
let sent: (Sent & { resolve: () => void; reject: (error: Error) => void })[];
/** What Radix calls on Escape and after the close, held for the dialog that is open. */
let dismiss: () => void;
let closeAutoFocus: (event: { preventDefault: () => void }) => void;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualHooks = { ...(await import("../hooks/use-duties")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({ can: (required: OrganizationRole) => hasRole(role, required) }),
}));
mock.module("../hooks/use-duties", () => ({
  ...actualHooks,
  useDutyAction: () => ({
    mutateAsync: (request: Sent) =>
      new Promise<void>((resolve, reject) => void sent.push({ ...request, resolve, reject })),
  }),
}));

// A Radix portal needs a browser, so the parts of the dialog render in place and its
// content only while it is open. The confirm flow and the refusal shown are real.
type DialogProps = { open: boolean; onOpenChange: (open: boolean) => void; children: ReactNode };
const Open = createContext(false);
const Part = ({ children }: { children: ReactNode }) => <div>{children}</div>;
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, onOpenChange, children }: DialogProps) => {
    if (open) dismiss = () => onOpenChange(false);
    return <Open.Provider value={open}>{children}</Open.Provider>;
  },
  DialogContent: (props: { children: ReactNode; onCloseAutoFocus: typeof closeAutoFocus }) => {
    if (!useContext(Open)) return null;
    closeAutoFocus = props.onCloseAutoFocus;
    return <div role="dialog">{props.children}</div>;
  },
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: Part,
}));
afterAll(() => {
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("../hooks/use-duties", () => actualHooks);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
});

const { DutyActions } = await import("./duty-actions");

const duty: DutyDetailResponse = {
  id: "duty-1",
  name: "Update dependencies",
  status: "STOPPED",
  agent: { id: "agent-1", name: "Builder Bot" },
  namedUser: { id: "user-1", name: "Sample Person" },
  repository: { id: "repo-1", name: "sample-app" },
  workflowName: "maintain",
  maxRunsPerDay: 1,
  maxTicketStartsPerWeek: 3,
  startTime: "06:30",
  goal: "Sample goal",
  version: 7,
};

const page = (changes: Partial<DutyDetailResponse>) => (
  <NextIntlClientProvider
    locale="en"
    messages={{ ...sharedMessages, ...appMessages }}
    timeZone="Europe/Istanbul"
  >
    <DutyActions duty={{ ...duty, ...changes }} />
  </NextIntlClientProvider>
);

/** The buttons as a person sees them; those of an open dialog follow the ones of the page. */
async function open(changes: Partial<DutyDetailResponse> = {}) {
  const screen = await renderLive(page(changes));
  const buttons = () => screen.byTag("button");
  return {
    ...screen,
    labels: () => buttons().map((button) => button.text),
    press: async (label: string) => {
      const found = buttons().filter((button) => button.text === label);
      if (found.length === 0) throw new Error(`No button ${label}`);
      await found.at(-1)?.click();
    },
    reload: (next: Partial<DutyDetailResponse>) => screen.rerender(page(next)),
    titles: () => screen.byTag("h2").map((title) => title.text),
    alerts: () => screen.byAttribute("role", "alert").map((alert) => alert.text),
  };
}

beforeEach(() => {
  setSystemTime(new Date("2026-12-29T12:00:00Z"));
  role = "ADMIN";
  sent = [];
});
afterEach(async () => {
  await cleanup();
  mock.restore();
  setSystemTime();
});

test.each([
  ["ADMIN", "STOPPED", ["Start duty"]],
  ["ADMIN", "PAUSED", ["Start duty", "Stop duty"]],
  ["OWNER", "ACTIVE", ["Stop duty"]],
  ["MEMBER", "PAUSED", []],
] as [OrganizationRole, DutyStatus, string[]][])(
  "offers %s on a duty that is %s: %p",
  async (viewer, status, labels) => {
    role = viewer;
    const screen = await open({ status });
    expect(screen.labels()).toEqual(labels);
    const groups = screen.byAttribute("aria-label", "Start or stop this duty");
    expect(groups).toHaveLength(viewer === "MEMBER" ? 0 : 1);
  }
);

test("asks before a start in full, and sends nothing on Go back", async () => {
  const screen = await open();
  await screen.press("Start duty");
  expect(screen.titles()).toEqual(["Start Update dependencies?"]);
  expect(screen.text()).toContain(
    "Builder Bot will work on this duty on its own, once a day at 06:30 UTC (09:30 GMT+3). " +
      "The first time is Dec 30, 2026, 09:30 GMT+3. It works towards the goal on this page, " +
      "with at most 1 run a day and 3 ticket starts in 7 days. You become the approver of this " +
      "duty. It goes on until someone stops it."
  );
  await screen.press("Go back");
  expect(screen.titles()).toEqual([]);
  expect(sent).toEqual([]);
});

test("asks before a stop in full, sends it once confirmed and closes on success", async () => {
  const screen = await open({ status: "ACTIVE" });
  await screen.press("Stop duty");
  expect(screen.titles()).toEqual(["Stop Update dependencies?"]);
  expect(screen.text()).toContain(
    "This duty starts no new runs from now on. If one of its runs is queued or running, that run " +
      "is cancelled now: the agent stops working on it, and its session ends. Runs of tickets " +
      "that this duty already started go on; cancel those on the ticket. The duty stays stopped " +
      "until a person starts it again."
  );
  expect(sent).toEqual([]);
  await screen.press("Stop duty");
  expect(sent).toMatchObject([{ action: "stop", duty: { id: "duty-1" } }]);
  await screen.act(() => sent[0]?.resolve());
  expect(screen.titles()).toEqual([]);
});

test.each([
  ["Bot\u202Eevil", "Bot⟨U+202E⟩evil will work"],
  [null, "The agent will work"],
  [" ", "The agent will work"],
])("words the agent %p as %p", async (name, text) => {
  const screen = await open({ name: "Up\u200Bdate", agent: { id: "agent-1", name } });
  await screen.press("Start duty");
  expect(screen.titles()).toEqual(["Start Up⟨U+200B⟩date?"]);
  expect(screen.text()).toContain(text);
});

test("moves the first time on when it passes while the dialog is open", async () => {
  const ticks: (() => void)[] = [];
  spyOn(globalThis, "setInterval").mockImplementation(((tick: () => void) => {
    ticks.push(tick);
    return 0;
  }) as unknown as typeof setInterval);
  setSystemTime(new Date("2026-12-29T06:29:30Z"));
  const screen = await open();
  await screen.press("Start duty");
  expect(screen.text()).toContain("The first time is Dec 29, 2026, 09:30 GMT+3.");
  setSystemTime(new Date("2026-12-29T06:30:30Z"));
  await screen.act(() => ticks.forEach((tick) => tick()));
  expect(screen.text()).toContain("The first time is Dec 30, 2026, 09:30 GMT+3.");
});

test("starts the version read when the dialog opened, not one loaded behind it", async () => {
  const screen = await open();
  await screen.press("Start duty");
  await screen.reload({ name: "Another name", maxRunsPerDay: 9, version: 8 });
  expect(screen.titles()).toEqual(["Start Update dependencies?"]);
  expect(screen.text()).toContain("at most 1 run a day");
  await screen.press("Start duty");
  expect(sent).toMatchObject([{ action: "start", duty: { version: 7 } }]);
});

test("keeps a refusal when the reload takes the button away, then focuses the group", async () => {
  const screen = await open();
  await screen.press("Start duty");
  await screen.press("Start duty");
  await screen.reload({ status: "ACTIVE", version: 8 });
  await screen.act(() => sent[0]?.reject(new SkillsApiError("Conflict", 409, "SKL_DTY_002")));
  expect(screen.labels()).toEqual(["Stop duty", "Go back", "Start duty"]);
  expect(screen.alerts()).toEqual([appMessages.duties.errors.SKL_DTY_002]);

  await screen.press("Go back");
  expect(screen.labels()).toEqual(["Stop duty"]);
  const preventDefault = mock(() => undefined);
  await screen.act(() => closeAutoFocus({ preventDefault }));
  expect(preventDefault).toHaveBeenCalledTimes(1);
  expect(screen.byAttribute("tabIndex", "-1").map((group) => group.focused())).toEqual([true]);
});

test.each(["resolve", "reject"] as const)(
  "a start that answers late (%s) leaves the open Stop dialog usable",
  async (outcome) => {
    const screen = await open({ status: "PAUSED" });
    await screen.press("Start duty");
    await screen.press("Start duty");
    // Escape closes a dialog while its request still runs.
    await screen.act(() => dismiss());
    await screen.press("Stop duty");
    await screen.act(() => sent[0]?.[outcome](new SkillsApiError("No", 409, "SKL_DTY_003")));
    expect(screen.titles()).toEqual(["Stop Update dependencies?"]);
    expect(screen.alerts()).toEqual([]);
    await screen.press("Stop duty");
    expect(sent.map((request) => request.action)).toEqual(["start", "stop"]);
  }
);
