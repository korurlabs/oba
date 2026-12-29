import { afterAll, afterEach, beforeEach, expect, mock, setSystemTime, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";

import sharedMessages from "@oba/shared/locales/en";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { KayaApiError } from "@/lib/api/errors";
import appMessages from "@/locales/en.json";

import type { DutyListResponse, DutyQueryRequest } from "../schemas";

// Only the answer of the list is a stand-in; the page, its words and its URL state are real.
let answer: { data?: ReturnType<typeof listed>; error: Error | null };
let asked: DutyQueryRequest[];
const refetch = mock(async () => undefined);

// A copy, not the namespace: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mock back for the files that run later.
const actualHooks = { ...(await import("../hooks/use-duties")) };
mock.module("../hooks/use-duties", () => ({
  ...actualHooks,
  useDuties: (params: DutyQueryRequest) => {
    asked.push(params);
    return { data: undefined, ...answer, refetch };
  },
}));
afterAll(() => void mock.module("../hooks/use-duties", () => actualHooks));

const { DutiesPage } = await import("./duties-page");

const duty: DutyListResponse = {
  id: "duty/1",
  name: "Update dependencies",
  status: "PAUSED",
  agent: { id: "agent-1", name: "Builder Bot" },
  namedUser: { id: "user-1", name: "Sample Person" },
  repository: { id: "repo-1", name: "sample-app" },
  workflowName: "maintain",
  maxRunsPerDay: 1,
  maxTicketStartsPerWeek: 3,
  startTime: "06:30",
};

function listed(data: DutyListResponse[], currentPage = 1, totalPages = 1) {
  return { success: true, data, pagination: { totalElements: 60, totalPages, currentPage } };
}

const open = async (searchParams = "", timeZone = "UTC", urls: string[] = []) => {
  const messages = { ...sharedMessages, ...appMessages };
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={messages} timeZone={timeZone}>
      <NuqsTestingAdapter
        searchParams={searchParams}
        onUrlUpdate={(e) => void urls.push(e.queryString)}
      >
        <DutiesPage />
      </NuqsTestingAdapter>
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen;
};

beforeEach(() => {
  setSystemTime(new Date("2026-12-01T12:00:00Z"));
  answer = { error: null };
  asked = [];
});
afterEach(async () => {
  await cleanup();
  setSystemTime();
});

test("shows that it loads until the first answer", async () => {
  const screen = await open();
  expect(screen.byAttribute("aria-label", "Loading")).toHaveLength(1);
  expect(screen.text()).not.toContain("No duties");
});

test("shows a duty with its five fields and links to it and to its agent's runs", async () => {
  answer.data = listed([duty]);
  const screen = await open("", "Europe/Istanbul");
  const texts = (tag: string) => screen.byTag(tag).map(({ text }) => text);
  expect(texts("th").join("|")).toBe("Name|Status|Agent|Daily time|Told about problems");
  expect(texts("td")).toEqual([
    "Update dependencies",
    "Paused by the Agents app",
    "Builder Bot",
    "06:30 UTC (09:30 GMT+3)",
    "Sample Person",
  ]);
  expect(screen.byText("Update dependencies")?.attribute("href")).toBe("/duties/duty%2F1");
  expect(screen.byText("Builder Bot")?.attribute("href")).toBe("/runs?agentUserId=agent-1");
});

test("offers another try after a failed load", async () => {
  answer.error = new KayaApiError("The server says no", 500, "GEN_INT_001");
  const screen = await open();
  expect(screen.text()).toContain("This page could not be loaded");
  await screen.byText("Try again")?.click();
  expect(refetch).toHaveBeenCalledTimes(1);
});

test("tells a member that the duties cannot be shown, not that loading failed", async () => {
  answer.error = new KayaApiError("Forbidden", 403, "ORG_SEC_003");
  const text = (await open()).text();
  expect(text).toContain("The duties cannot be shown");
  expect(text).toContain("Only an admin or owner can see, start and stop duties.");
  expect(text).not.toContain("could not be loaded");
});

/** On the way back from an empty later page, its answer stays on screen while page 1 loads. */
test.each([
  ["", 1, "No duties yet"],
  ["?page=9", 9, "No duties on this page"],
  ["", 9, "No duties on this page"],
])("at %p with the empty page %d on screen it says %p", async (search, shown, title) => {
  answer.data = listed([], shown);
  expect((await open(search)).text()).toContain(title);
});

test("keeps the rows when a reload fails and says why", async () => {
  answer = { data: listed([duty]), error: new KayaApiError("No", 403, "ORG_SEC_003") };
  const text = (await open()).text();
  expect(text).toContain("Update dependencies");
  expect(text).toContain("The latest reload failed, showing the previous data: Only an admin");
});

test("keeps the page in the URL and asks for 25 duties of it", async () => {
  answer.data = listed([duty], 2, 3);
  const urls: string[] = [];
  const screen = await open("?page=2", "UTC", urls);
  expect(asked[0]).toEqual({ page: 2, amount: 25 });
  expect(screen.text()).toContain("60 duties");
  await screen.byText("Older")?.click();
  await screen.settle();
  expect(asked.at(-1)).toEqual({ page: 3, amount: 25 });
  expect(urls).toEqual(["?page=3"]);
});

test.each(["?page=0", "?page=-4", "?page=x", ""])("reads %p as the first page", async (search) => {
  await open(search);
  expect(asked[0]).toEqual({ page: 1, amount: 25 });
});
