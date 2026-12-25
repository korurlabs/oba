import { afterEach, beforeEach, describe, expect, setSystemTime, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import { useModifiedText } from "./use-modified-text";

// The viewer is in Istanbul (UTC+3) on Thursday, Dec 17, 2026 at 12:00 local time.
const NOW = "2026-12-17T09:00:00Z";
const ISTANBUL = "Europe/Istanbul";
const MESSAGES = { en, nl, tr };

function Probe({ value }: { value: string }) {
  const modifiedText = useModifiedText();
  return <p>{modifiedText(value)}</p>;
}

async function modified(
  value: string,
  locale: keyof typeof MESSAGES = "en",
  timeZone = ISTANBUL
): Promise<string> {
  const screen = await renderLive(
    <NextIntlClientProvider locale={locale} messages={MESSAGES[locale]} timeZone={timeZone}>
      <Probe value={value} />
    </NextIntlClientProvider>
  );
  return screen.byTag("p")[0]?.text ?? "";
}

beforeEach(() => {
  setSystemTime(new Date(NOW));
});

afterEach(async () => {
  setSystemTime();
  await cleanup();
});

describe("useModifiedText", () => {
  test("a change today shows the time of day in the viewer's zone", async () => {
    expect(await modified("2026-12-17T11:32:00Z")).toBe("Today 14:32");
  });

  test("a change yesterday shows the time of day", async () => {
    expect(await modified("2026-12-16T06:10:00Z")).toBe("Yesterday 09:10");
  });

  test("today and yesterday follow the viewer's calendar day, not the UTC day", async () => {
    // 22:30 UTC on Dec 16 is already 01:30 on Dec 17 in Istanbul.
    expect(await modified("2026-12-16T22:30:00Z")).toBe("Today 01:30");
    expect(await modified("2026-12-16T22:30:00Z", "en", "UTC")).toBe("Yesterday 22:30");
  });

  test("an older day of this year shows the month and day without the year", async () => {
    expect(await modified("2026-12-03T10:00:00Z")).toBe("Dec 3");
  });

  test("a day of an earlier year shows the year", async () => {
    expect(await modified("2025-12-03T10:00:00Z")).toBe("Dec 3, 2025");
  });

  test("the year is the viewer's: New Year's Eve in UTC is already the new year in Istanbul", async () => {
    setSystemTime(new Date("2027-03-01T09:00:00Z"));
    expect(await modified("2026-12-31T22:00:00Z")).toBe("Jan 1");
    expect(await modified("2026-12-31T22:00:00Z", "en", "UTC")).toBe("Dec 31, 2026");
  });

  test("the words and the day follow the app language", async () => {
    expect(await modified("2026-12-17T11:32:00Z", "nl")).toBe("Vandaag 14:32");
    expect(await modified("2026-12-16T06:10:00Z", "tr")).toBe("Dün 09:10");
    expect(await modified("2025-12-03T10:00:00Z", "nl")).toBe("3 dec 2025");
    expect(await modified("2026-12-03T10:00:00Z", "tr")).toBe("3 Ara");
  });
});
