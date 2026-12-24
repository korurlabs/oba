import { afterEach, describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "../../testing/live-render";
import type { Locale } from "../../types";
import { useDateFormat } from "./use-date-format";

const languages: PropertyDescriptor | undefined = Object.getOwnPropertyDescriptor(
  navigator,
  "languages"
);

afterEach(async () => {
  await cleanup();
  if (languages) Object.defineProperty(navigator, "languages", languages);
  else delete (navigator as unknown as Record<string, unknown>).languages;
});

const NOON: string = "2026-12-22T12:30:00Z";

function Time() {
  const { formatTime, hoursOfDay } = useDateFormat();
  return <p>{`${formatTime(NOON)} is ${hoursOfDay(NOON)}`}</p>;
}

async function textFor(language: string, timeZone: string): Promise<string> {
  Object.defineProperty(navigator, "languages", { value: [language], configurable: true });
  const screen = await renderLive(
    <NextIntlClientProvider locale={"en" as Locale} messages={{}} timeZone={timeZone}>
      <Time />
    </NextIntlClientProvider>
  );
  return screen.text();
}

describe("hoursOfDay", () => {
  test("is the viewer's time of day, whatever separator their region writes", async () => {
    expect(await textFor("en-US", "Europe/Istanbul")).toBe("15:30 is 15.5");
    expect(await textFor("en-DK", "Europe/Istanbul")).toBe("15.30 is 15.5");
  });

  test("starts the day at 0, not at 24", async () => {
    expect(await textFor("en-US", "Pacific/Auckland")).toBe("01:30 is 1.5");
    expect(await textFor("en-US", "Asia/Kamchatka")).toBe("00:30 is 0.5");
  });
});
