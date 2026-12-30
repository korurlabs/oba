import { afterAll, afterEach, beforeEach, expect, mock, setSystemTime, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";

import sharedMessages from "@oba/shared/locales/en";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { SkillsApiError } from "@/lib/api/errors";
import { hasRole, type OrganizationRole } from "@/lib/identity/schemas";
import appMessages from "@/locales/en.json";

import type { DutyDetailResponse, DutyJournalQueryRequest } from "../schemas";

// The answers of the reads, and the actions, which have their own test, are stand-ins.
let answer: { data?: { success: true; data: DutyDetailResponse }; error: Error | null };
const refetch = mock(async () => undefined);
let role: OrganizationRole;
const read = mock((dutyId: string) => ({ data: undefined, ...answer, refetch, dutyId }));
let journalAnswer: { data?: { success: true; data: [] }; error: Error | null };
const journalRefetch = mock(async () => undefined);
const journalRead = mock((dutyId: string, params: DutyJournalQueryRequest) => ({
  data: undefined,
  ...journalAnswer,
  refetch: journalRefetch,
  dutyId,
  params,
}));

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualHooks = { ...(await import("../hooks/use-duties")) };
const actualActions = { ...(await import("./duty-actions")) };
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({ can: (required: OrganizationRole) => hasRole(role, required) }),
}));
mock.module("../hooks/use-duties", () => ({
  ...actualHooks,
  useDuty: read,
  useDutyJournal: journalRead,
}));
mock.module("./duty-actions", () => ({
  DutyActions: ({ duty }: { duty: DutyDetailResponse }) => <p>{`Actions of ${duty.id}`}</p>,
}));
afterAll(() => {
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("../hooks/use-duties", () => actualHooks);
  mock.module("./duty-actions", () => actualActions);
});

const { DutyDetail } = await import("./duty-detail");

const duty: DutyDetailResponse = {
  id: "duty-1",
  name: "Update dependencies",
  status: "PAUSED",
  agent: { id: "agent-1", name: "Builder Bot" },
  namedUser: { id: "user-1", name: "Sample Person" },
  repository: { id: "repo-1", name: "sample-app" },
  workflowName: "maintain",
  maxRunsPerDay: 2,
  maxTicketStartsPerWeek: 5,
  startTime: "06:30",
  goal: "Keep it <b>small</b>\n<script>alert(1)</script>\n**No** majors\u202E.",
  version: 7,
};

const open = async () => {
  const messages = { ...sharedMessages, ...appMessages };
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="Europe/Istanbul">
      <NuqsTestingAdapter>
        <DutyDetail dutyId="duty-1" />
      </NuqsTestingAdapter>
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen;
};

beforeEach(() => {
  setSystemTime(new Date("2026-12-29T12:00:00Z"));
  answer = { error: null };
  role = "ADMIN";
  refetch.mockClear();
  journalAnswer = { data: { success: true, data: [] }, error: null };
  journalRead.mockClear();
  journalRefetch.mockClear();
});
afterEach(async () => {
  await cleanup();
  setSystemTime();
});

test("shows that it loads, with the way back to the list", async () => {
  const screen = await open();
  expect(read).toHaveBeenLastCalledWith("duty-1");
  expect(screen.byAttribute("aria-label", "Loading")).toHaveLength(1);
  expect(screen.byText("All duties")?.attribute("href")).toBe("/duties");
  expect(screen.text()).not.toContain("Actions of");
  expect(journalRead).not.toHaveBeenCalled();
});

test("shows every field, the actions and the goal as plain text", async () => {
  answer.data = { success: true, data: duty };
  const screen = await open();
  expect(screen.byTag("h1").map((title) => title.text)).toEqual(["Update dependencies"]);
  const values = screen.byTag("dd").map((value) => value.text);
  expect(screen.byTag("dt").map((label, index) => [label.text, values[index]])).toEqual([
    ["Status", "Paused by the Skills app"],
    ["Repository", "sample-app"],
    ["Workflow", "maintain"],
    ["Daily time", "06:30 UTC (09:30 GMT+3)"],
    ["Runs a day, at most", "2"],
    ["Ticket starts in 7 days, at most", "5"],
  ]);
  expect(screen.byText("sample-app")?.attribute("href")).toBe("/repositories/repo-1");
  expect(screen.text()).toContain("Actions of duty-1");
  // As typed, never as markup, and with the hidden character marked.
  expect(screen.byTag("pre").map((goal) => goal.text)).toEqual([
    "Keep it <b>small</b>\n<script>alert(1)</script>\n**No** majors⟨U+202E⟩.",
  ]);
  for (const tag of ["b", "script", "strong"]) expect(screen.byTag(tag)).toEqual([]);
});

test.each([
  ["GEN_INT_001", "This page could not be loaded", "The server says no"],
  ["SKL_DTY_001", "This duty does not exist", appMessages.duties.errors.SKL_DTY_001],
  ["GEN_API_001", "This duty does not exist", appMessages.duties.errors.GEN_API_001],
  ["ORG_SEC_003", "The duties cannot be shown", appMessages.duties.errors.ORG_SEC_003],
  ["AGT_SEC_002", "The duties cannot be shown", appMessages.duties.errors.AGT_SEC_002],
])("a read refused with %s says so and offers another try", async (code, title, reason) => {
  answer.error = new SkillsApiError("The server says no", 400, code);
  const screen = await open();
  expect(screen.text()).toContain(title);
  expect(screen.text()).toContain(reason);
  expect(screen.byText("All duties")?.attribute("href")).toBe("/duties");
  await screen.byText("Try again")?.click();
  expect(refetch).toHaveBeenCalledTimes(1);
  expect(journalRead).not.toHaveBeenCalled();
});

test("keeps the duty when a reload fails and says why", async () => {
  answer.data = { success: true, data: duty };
  answer.error = new SkillsApiError("The server says no", 500, "GEN_INT_001");
  const text = (await open()).text();
  expect(text).toContain("Update dependencies");
  expect(text).toContain("Actions of duty-1");
  expect(text).toContain("showing the previous data: The server says no");
});

test("reads the journal of the shown duty", async () => {
  answer.data = { success: true, data: duty };
  const screen = await open();
  expect(journalRead).toHaveBeenLastCalledWith("duty-1", { page: 1, amount: 25 });
  expect(screen.byTag("h2").map((title) => title.text)).toContain("Journal");
});

test("keeps the duty and its actions when the journal cannot be read", async () => {
  answer.data = { success: true, data: duty };
  journalAnswer = { error: new SkillsApiError("The server says no", 500, "GEN_INT_001") };
  const screen = await open();
  expect(screen.text()).toContain("The journal could not be loaded");
  expect(screen.byTag("h1").map((title) => title.text)).toEqual(["Update dependencies"]);
  expect(screen.byTag("dd")).toHaveLength(6);
  expect(screen.byTag("pre")).toHaveLength(1);
  expect(screen.text()).toContain("Actions of duty-1");
  await screen.byText("Try again")?.click();
  expect(journalRefetch).toHaveBeenCalledTimes(1);
  expect(refetch).not.toHaveBeenCalled();
});

const editLinks = async () =>
  (await open()).byAttribute("href", "/duties/duty-1/edit").map(({ text }) => text);

test.each(["ADMIN", "OWNER"] as const)("offers %s to change the duty", async (who) => {
  role = who;
  answer.data = { success: true, data: duty };
  expect(await editLinks()).toEqual([appMessages.pages.titles.editDuty]);
});

test("offers a member no change of the duty", async () => {
  role = "MEMBER";
  answer.data = { success: true, data: duty };
  expect(await editLinks()).toEqual([]);
});

test("offers no change before the duty is there", async () => {
  expect(await editLinks()).toEqual([]);
});
