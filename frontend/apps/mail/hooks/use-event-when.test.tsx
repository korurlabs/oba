import { afterEach, describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { EventTime } from "@/lib/event-time";
import { useEventWhen } from "./use-event-when";

const languages: PropertyDescriptor | undefined = Object.getOwnPropertyDescriptor(
  navigator,
  "languages"
);

afterEach(async () => {
  await cleanup();
  if (languages) Object.defineProperty(navigator, "languages", languages);
  else delete (navigator as unknown as Record<string, unknown>).languages;
});

const WHOLE_DAY: EventTime = { isAllDay: true, startDate: "2026-12-29", endDate: "2026-12-29" };
const WITH_HOURS: EventTime = {
  isAllDay: false,
  startsAt: "2026-12-29T09:00:00Z",
  endsAt: "2026-12-29T10:00:00Z",
};

function When({ time }: { time: EventTime }) {
  const when = useEventWhen();
  return <p>{when(time).days}</p>;
}

async function daysFor(time: EventTime, language: string): Promise<string> {
  Object.defineProperty(navigator, "languages", { value: [language], configurable: true });
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="Europe/Amsterdam">
      <When time={time} />
    </NextIntlClientProvider>
  );
  const text = screen.text();
  await cleanup();
  return text;
}

describe("useEventWhen", () => {
  test("names a whole day as a day with hours, in the browser's region for the app language", async () => {
    const wholeDay = await daysFor(WHOLE_DAY, "en-GB");
    // ICU builds differ on the comma after the weekday, so only the region's day-before-month order is pinned.
    expect(wholeDay).toContain("Tuesday");
    expect(wholeDay).toContain("29 December 2026");
    expect(wholeDay).toBe(await daysFor(WITH_HOURS, "en-GB"));
  });

  test("names a whole day as a day with hours without a region", async () => {
    const wholeDay = await daysFor(WHOLE_DAY, "en-US");
    expect(wholeDay).toContain("Tuesday");
    expect(wholeDay).toContain("December 29, 2026");
    expect(wholeDay).toBe(await daysFor(WITH_HOURS, "en-US"));
  });
});
