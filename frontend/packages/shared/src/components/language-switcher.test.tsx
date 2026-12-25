import { afterAll, afterEach, beforeEach, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";

import { guardLanguageSwitch } from "../libs/i18n/language-switch-guard";
import { cleanup, renderLive } from "../testing/live-render";

let refreshes: number;

const actualNavigation = { ...(await import("next/navigation")) };
mock.module("next/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({
    refresh: () => {
      refreshes += 1;
    },
  }),
}));
afterAll(() => {
  mock.module("next/navigation", () => actualNavigation);
});

const { useLanguageSwitch } = await import("./language-switcher");

function SwitchToTurkish() {
  const { handleLanguageChange } = useLanguageSwitch(["en", "tr"]);
  return <button onClick={() => handleLanguageChange("tr")}>Switch</button>;
}

async function pressSwitch(): Promise<string | undefined> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={{}} timeZone="UTC">
      <SwitchToTurkish />
    </NextIntlClientProvider>
  );
  Object.assign(window, { location: { origin: "http://localhost", pathname: "/", search: "" } });
  await screen.byTag("button")[0]?.click();
  return document.cookie;
}

beforeEach(() => {
  refreshes = 0;
});
afterEach(cleanup);

test("a language switch that a screen refuses changes nothing", async () => {
  const release = guardLanguageSwitch(() => false);
  try {
    expect(await pressSwitch()).toBeFalsy();
    expect(refreshes).toBe(0);
  } finally {
    release();
  }
});

test("a language switch goes ahead when every screen agrees, or none asks", async () => {
  const release = guardLanguageSwitch(() => true);
  expect(await pressSwitch()).toContain("=tr;");
  release();
  await pressSwitch();
  expect(refreshes).toBe(2);
});
