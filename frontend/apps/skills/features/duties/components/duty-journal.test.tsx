import { afterAll, afterEach, beforeEach, expect, mock, spyOn, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";

import sharedMessages from "@oba/shared/locales/en";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import { SkillsApiError } from "@/lib/api/errors";
import appMessages from "@/locales/en.json";

import type { DutyJournalEntryListResponse, DutyJournalQueryRequest } from "../schemas";

// Only the answer of the journal is a stand-in; the section, its words and its URL state are real.
let answer: { data?: ReturnType<typeof listed>; error: Error | null };
let asked: { dutyId: string; params: DutyJournalQueryRequest }[];
const refetch = mock(async () => undefined);

// A copy, not the namespace: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mock back for the files that run later.
const actualHooks = { ...(await import("../hooks/use-duties")) };
mock.module("../hooks/use-duties", () => ({
  ...actualHooks,
  useDutyJournal: (dutyId: string, params: DutyJournalQueryRequest) => {
    asked.push({ dutyId, params });
    return { data: undefined, ...answer, refetch };
  },
}));
afterAll(() => void mock.module("../hooks/use-duties", () => actualHooks));

const { DutyJournal } = await import("./duty-journal");

const entry: DutyJournalEntryListResponse = {
  id: "entry-1",
  runId: "run-1",
  createdAt: "2026-12-28T22:15:00Z",
  observation: "Two packages are behind.",
  action: "Opened one pull request.",
  reason: "The goal asks for current packages.",
};

function listed(data: DutyJournalEntryListResponse[], currentPage = 1, totalPages = 1) {
  return { success: true, data, pagination: { totalElements: 60, totalPages, currentPage } };
}

const failure = () => new SkillsApiError("The server says no", 500, "GEN_INT_001");

const open = async (searchParams = "", timeZone = "UTC", urls: string[] = []) => {
  const messages = { ...sharedMessages, ...appMessages };
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={messages} timeZone={timeZone}>
      <NuqsTestingAdapter
        searchParams={searchParams}
        onUrlUpdate={(e) => void urls.push(e.queryString)}
      >
        <DutyJournal dutyId="duty-1" />
      </NuqsTestingAdapter>
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen;
};

const press = async (screen: Screen, label: string) => {
  await screen.byText(label)?.click();
  await screen.settle();
};
const headingFocused = (screen: Screen) => screen.byTag("h2")[0]?.focused();
const texts = (screen: Screen, tag: string) => screen.byTag(tag).map(({ text }) => text);
const askedPage = (page: number) => ({ dutyId: "duty-1", params: { page, amount: 25 } });

beforeEach(() => {
  answer = { error: null };
  asked = [];
  refetch.mockClear();
});
afterEach(cleanup);

test("shows that it loads until the first answer", async () => {
  const screen = await open();
  expect(screen.byAttribute("aria-label", "Loading the journal")).toHaveLength(1);
  expect(texts(screen, "h2")).toEqual(["Journal"]);
  expect(screen.text()).not.toContain("No entries");
});

test("says why the journal could not be loaded and keeps the focus on another try", async () => {
  answer.error = failure();
  const screen = await open();
  expect(screen.text()).toContain("The journal could not be loaded");
  expect(screen.text()).toContain("The server says no");
  expect(screen.byAttribute("aria-label", "Loading the journal")).toEqual([]);
  expect(headingFocused(screen)).toBe(false);
  await press(screen, "Try again");
  expect(refetch).toHaveBeenCalledTimes(1);
  expect(headingFocused(screen)).toBe(true);
});

test("keeps the entries when a reload fails and says why", async () => {
  answer = { data: listed([entry]), error: failure() };
  const screen = await open();
  expect(screen.byTag("li")).toHaveLength(1);
  expect(screen.text()).toContain("showing the previous data: The server says no");
  expect(screen.text()).not.toContain("could not be loaded");
});

test("keeps the empty answer when a reload fails and says why", async () => {
  answer = { data: listed([]), error: failure() };
  const text = (await open()).text();
  expect(text).toContain("showing the previous data: The server says no");
  expect(text).toContain("No entries yet");
  expect(text).not.toContain("could not be loaded");
});

test("says that a duty has no entries yet", async () => {
  answer.data = listed([]);
  const screen = await open();
  expect(screen.text()).toContain("No entries yet");
  expect(screen.text()).toContain("The runs of this duty have written nothing down so far.");
  expect(screen.byTag("button")).toEqual([]);
});

test("shows each entry's labelled texts in the order of the answer", async () => {
  answer.data = listed([
    { ...entry, id: "entry-2", observation: "Seen second." },
    { ...entry, id: "entry-1", createdAt: "2026-12-29T08:00:00Z", observation: "Seen first." },
  ]);
  const screen = await open();
  expect(texts(screen, "dt")).toEqual([
    "What it saw",
    "What it did",
    "Why",
    "What it saw",
    "What it did",
    "Why",
  ]);
  expect(texts(screen, "dd")).toEqual([
    "Seen second.",
    entry.action,
    entry.reason,
    "Seen first.",
    entry.action,
    entry.reason,
  ]);
  expect(screen.byTag("time").map((time) => time.attribute("dateTime"))).toEqual([
    "2026-12-28T22:15:00Z",
    "2026-12-29T08:00:00Z",
  ]);
});

test("asks for 25 entries of the page in the URL", async () => {
  answer.data = listed([entry], 2, 3);
  await open("?journalPage=2");
  expect(asked[0]).toEqual(askedPage(2));
});

test.each([
  ["", 1, "Older", 2, "?journalPage=2"],
  ["?journalPage=2", 2, "Older", 3, "?journalPage=3"],
  ["?journalPage=2", 2, "Newer", 1, ""],
])("from %p on page %d, %p asks for page %d", async (search, shown, label, next, url) => {
  answer.data = listed([entry], shown, 3);
  const urls: string[] = [];
  const screen = await open(search, "UTC", urls);
  expect(headingFocused(screen)).toBe(false);
  await press(screen, label);
  expect(asked.at(-1)).toEqual(askedPage(next));
  expect(urls).toEqual([url]);
  expect(headingFocused(screen)).toBe(true);
});

test.each([
  ["?journalPage=0", 1],
  ["?journalPage=-4", 1],
  ["?journalPage=x", 1],
  ["", 1],
  ["?journalPage=20000", 10_000],
])("reads %p as page %d", async (search, page) => {
  await open(search);
  expect(asked[0]).toEqual(askedPage(page));
});

test("past the end offers the first page instead of the paging row", async () => {
  answer.data = listed([], 9, 3);
  const urls: string[] = [];
  const screen = await open("?journalPage=9", "UTC", urls);
  expect(screen.text()).toContain("No entries on this page");
  expect(screen.text()).toContain("The journal ends before this page.");
  expect(screen.text()).not.toContain("No entries yet");
  expect(screen.byTag("nav")).toEqual([]);
  await press(screen, "First page");
  expect(asked.at(-1)).toEqual(askedPage(1));
  expect(urls).toEqual([""]);
  expect(headingFocused(screen)).toBe(true);
});

/** On the way back from an empty later page, its answer stays on screen while page 1 loads. */
test("words an empty answer by its own page, not by the page in the URL", async () => {
  answer.data = listed([], 9, 3);
  const text = (await open()).text();
  expect(text).toContain("No entries on this page");
  expect(text).not.toContain("No entries yet");
});

test("shows markup and addresses as typed, never as elements or links", async () => {
  const markup =
    '<b>bold</b> <script>alert(1)</script> <img src="x"> **strong** ' +
    "![image](https://example.com/page) [a link](https://example.com/page) https://example.com/page";
  const written = {
    observation: `Saw ${markup}`,
    action: `Did ${markup}`,
    reason: `Why ${markup}`,
  };
  answer.data = listed([{ ...entry, ...written }]);
  const screen = await open();
  expect(texts(screen, "dd")).toEqual([written.observation, written.action, written.reason]);
  for (const tag of ["a", "b", "script", "strong", "img"]) expect(screen.byTag(tag)).toEqual([]);
});

test("keeps the line breaks of each text", async () => {
  const written = { observation: "One\nTwo", action: "Three\n\nFour", reason: "Five\nSix" };
  answer.data = listed([{ ...entry, ...written }]);
  const screen = await open();
  expect(texts(screen, "dd")).toEqual([written.observation, written.action, written.reason]);
  for (const value of screen.byTag("dd")) {
    expect(value.attribute("className")?.split(" ")).toContain("whitespace-pre-wrap");
  }
});

test("marks a hidden character in each text and leaves a marker of the server as it is", async () => {
  answer.data = listed([
    {
      ...entry,
      observation: "Seen\u202E here",
      action: "Done\u202E here",
      reason: "Sent ⟨U+200B⟩ marked",
    },
  ]);
  expect(texts(await open(), "dd")).toEqual([
    "Seen⟨U+202E⟩ here",
    "Done⟨U+202E⟩ here",
    "Sent ⟨U+200B⟩ marked",
  ]);
});

test.each([
  ["UTC", "Dec 28, 2026, 22:15"],
  ["Europe/Istanbul", "Dec 29, 2026, 01:15"],
])("words the time of an entry in %s", async (timeZone, worded) => {
  answer.data = listed([entry]);
  const [time] = (await open("", timeZone)).byTag("time");
  expect(time?.text).toBe(worded);
  expect(time?.attribute("dateTime")).toBe("2026-12-28T22:15:00Z");
});

/** A text of an entry may repeat what a customer wrote, so it must not reach a log. */
test("writes no text of an entry to the console when a reload fails", async () => {
  const spies = (["log", "info", "warn", "error", "debug", "trace", "dir", "table"] as const).map(
    (method) => spyOn(console, method).mockImplementation(() => undefined)
  );
  try {
    answer = { data: listed([entry]), error: failure() };
    const screen = await open();
    expect(screen.text()).toContain(entry.observation);
    const logged = Bun.inspect(spies.flatMap((spy) => spy.mock.calls));
    for (const written of [entry.observation, entry.action, entry.reason]) {
      expect(logged).not.toContain(written);
    }
  } finally {
    for (const spy of spies) spy.mockRestore();
  }
});
