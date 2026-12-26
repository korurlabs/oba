import { afterEach, beforeEach, describe, expect, setSystemTime, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import { usePeriodLabel } from "./use-period-label";

const MESSAGES = { en, nl };

function Probe({ value }: { value: string }) {
  const periodLabel = usePeriodLabel();
  return <p>{periodLabel(value)}</p>;
}

async function label(
  value: string,
  locale: keyof typeof MESSAGES = "en",
  timeZone = "UTC"
): Promise<string> {
  const screen = await renderLive(
    <NextIntlClientProvider locale={locale} messages={MESSAGES[locale]} timeZone={timeZone}>
      <Probe value={value} />
    </NextIntlClientProvider>
  );
  return screen.byTag("p")[0]?.text ?? "";
}

beforeEach(() => {
  // A Thursday.
  setSystemTime(new Date("2026-12-17T12:00:00Z"));
});

afterEach(async () => {
  setSystemTime();
  await cleanup();
});

describe("usePeriodLabel", () => {
  test.each([
    ["2026-12-14T09:00:00Z", "This week"],
    ["2026-12-02T09:00:00Z", "Earlier in December"],
    ["2026-11-20T09:00:00Z", "November"],
    ["2025-11-20T09:00:00Z", "November 2025"],
  ])("a change on %s is under %s", async (value, heading) => {
    expect(await label(value)).toBe(heading);
  });

  test("a month that is written in lower case gets a capital as a heading", async () => {
    expect(await label("2026-11-20T09:00:00Z", "nl")).toBe("November");
    expect(await label("2025-10-20T09:00:00Z", "nl")).toBe("Oktober 2025");
  });

  test("the month is the one of the viewer's own day", async () => {
    // Already November 1 in Istanbul.
    expect(await label("2026-10-31T21:30:00Z", "en", "Europe/Istanbul")).toBe("November");
  });
});
