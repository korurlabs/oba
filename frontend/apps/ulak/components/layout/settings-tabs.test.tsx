import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import en from "@/locales/en.json";

// The row reads the path and pushes on the router, which a static render has
// not mounted; both are stand-ins. The tabs and the messages are real.
let pathname: string;
let pushed: string[];

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  usePathname: () => pathname,
  useRouter: () => ({ push: (href: string) => pushed.push(href) }),
}));

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { SETTINGS_TABS, SettingsTabs } = await import("./settings-tabs");

function render(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <SettingsTabs />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  pathname = "/settings";
  pushed = [];
});

describe("SettingsTabs", () => {
  test("lists Organization and Apps in order, as a labelled tab row", () => {
    expect(SETTINGS_TABS.map((tab) => tab.href)).toEqual(["/settings", "/settings/apps"]);
    const html = render();
    expect(html).toContain(`aria-label="${en.settingsTabs.label}"`);
    expect(html.indexOf(en.settingsTabs.organization)).toBeLessThan(
      html.indexOf(en.settingsTabs.apps)
    );
  });

  test("marks the Organization tab on /settings", () => {
    const html = render();
    expect(html).toMatch(/aria-selected="true"[^>]*>Organization</);
    expect(html).toMatch(/aria-selected="false"[^>]*>Apps</);
  });

  test("marks the Apps tab on /settings/apps", () => {
    pathname = "/settings/apps";
    const html = render();
    expect(html).toMatch(/aria-selected="true"[^>]*>Apps</);
    expect(html).toMatch(/aria-selected="false"[^>]*>Organization</);
  });

  test("marks no tab on a page below Apps, such as Kazan settings", () => {
    pathname = "/settings/apps/kazan";
    expect(render()).not.toContain('aria-selected="true"');
  });
});
