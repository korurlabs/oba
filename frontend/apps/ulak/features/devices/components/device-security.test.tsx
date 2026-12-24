import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import type { DeviceSecurity as DeviceSecurityState } from "../schemas";

const actualIntl = { ...(await import("next-intl")) };
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("@oba/shared/i18n/use-date-format", () => ({
  ...actualDateFormat,
  useDateFormat: () => ({ formatDateTime: (value: string) => `at(${value})` }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("@oba/shared/i18n/use-date-format", () => actualDateFormat);
});

const { DeviceSecurity } = await import("./device-security");

const security: DeviceSecurityState = {
  fileVaultEnabled: true,
  firewallEnabled: false,
  systemIntegrityProtectionEnabled: null,
  collectedAt: "2026-12-20T09:01:05Z",
};

const render = (value: DeviceSecurityState | null) =>
  renderToStaticMarkup(<DeviceSecurity security={value} />);

/** The markup of the description that follows one item's term. */
function stateOf(html: string, item: string): string {
  const start = html.indexOf(`>items.${item}<`);
  return html.slice(start, html.indexOf("</dd>", start));
}

describe("DeviceSecurity", () => {
  test("reads each protection as on, off or not reported", () => {
    const html = render(security);

    expect(stateOf(html, "fileVault")).toContain(">states.on<");
    expect(stateOf(html, "firewall")).toContain(">states.off<");
    expect(stateOf(html, "systemIntegrityProtection")).toContain(">states.unknown<");
  });

  test("never reads an unreported protection as off", () => {
    const html = render({ ...security, firewallEnabled: null });

    expect(stateOf(html, "firewall")).toContain(">states.unknown<");
    expect(html).not.toContain(">states.off<");
  });

  test("shows when Ulak read the state, in the viewer's zone", () => {
    const html = render(security);

    expect(html).toContain(">collectedAt<");
    expect(html).toContain("at(2026-12-20T09:01:05Z)");
  });

  test("says the Mac has not reported before its first security answer", () => {
    const html = render(null);

    expect(html).toContain(">title<");
    expect(html).toContain(">notReported<");
    expect(html).not.toContain("items.fileVault");
  });
});
