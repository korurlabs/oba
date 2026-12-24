import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import type { DeviceCompliance, DeviceFinding, DeviceStatus } from "../schemas";

// The findings hook is replaced by a fixed answer and the runtime config by a
// fixed Kazan origin, so the test reads the panel's states and links.
type FindingsResult = {
  data?: { data: DeviceCompliance };
  isLoading: boolean;
  isError: boolean;
  refetch: () => void;
};

let result: FindingsResult;

const actualIntl = { ...(await import("next-intl")) };
const actualHooks = { ...(await import("../hooks/use-device-findings")) };
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };
const actualProviders = { ...(await import("@oba/shared/providers")) };
const actualLoadError = {
  ...(await import("@/features/organizations/components/organization-load-error")),
};

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string, values?: Record<string, string>) =>
    values ? `${key}:${JSON.stringify(values)}` : key,
}));
mock.module("../hooks/use-device-findings", () => ({
  ...actualHooks,
  useDeviceFindings: () => result,
}));
mock.module("@oba/shared/i18n/use-date-format", () => ({
  ...actualDateFormat,
  useDateFormat: () => ({ formatDateTime: (value: string) => `at(${value})` }),
}));
mock.module("@oba/shared/providers", () => ({
  ...actualProviders,
  useRuntimeConfig: () => ({ appUrls: { kazan: "https://kazan.test" } }),
}));
mock.module("@/features/organizations/components/organization-load-error", () => ({
  ...actualLoadError,
  OrganizationLoadError: () => <p>load-error</p>,
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("../hooks/use-device-findings", () => actualHooks);
  mock.module("@oba/shared/i18n/use-date-format", () => actualDateFormat);
  mock.module("@oba/shared/providers", () => actualProviders);
  mock.module("@/features/organizations/components/organization-load-error", () => actualLoadError);
});

const { DeviceFindings } = await import("./device-findings");

const finding: DeviceFinding = {
  ticketKey: "OPS-42",
  title: "Mac C02XG2JHJG5J fails the device rule FILEVAULT",
  ruleKey: "FILEVAULT",
  priority: "P1",
  openedAt: "2026-12-22T09:00:00Z",
};

function answer(openFindings: DeviceFinding[]): FindingsResult {
  return {
    data: { data: { deviceId: "dev-1", openFindingCount: openFindings.length, openFindings } },
    isLoading: false,
    isError: false,
    refetch: () => undefined,
  };
}

function render(status: DeviceStatus = "ENROLLED"): string {
  return renderToStaticMarkup(
    <DeviceFindings organizationId="org-1" deviceId="dev-1" status={status} />
  );
}

beforeEach(() => {
  result = answer([finding]);
});

describe("DeviceFindings", () => {
  test("lists each open finding with its rule, priority, ticket and opening time", () => {
    const html = render();

    expect(html).toContain("title");
    expect(html).toContain(finding.title);
    expect(html).toContain("OPS-42");
    expect(html).toContain("rule:{&quot;rule&quot;:&quot;rules.FILEVAULT&quot;}");
    expect(html).toContain("priority:{&quot;priority&quot;:&quot;P1&quot;}");
    expect(html).toContain("openedAt:{&quot;date&quot;:&quot;at(2026-12-22T09:00:00Z)&quot;}");
  });

  test("labels a finding of the macOS vulnerabilities rule", () => {
    result = answer([{ ...finding, ruleKey: "MACOS_VULNERABILITIES" }]);

    expect(render()).toContain("rule:{&quot;rule&quot;:&quot;rules.MACOS_VULNERABILITIES&quot;}");
  });

  test("labels a finding of the installed app vulnerabilities rule", () => {
    result = answer([{ ...finding, ruleKey: "APP_VULNERABILITIES" }]);

    expect(render()).toContain("rule:{&quot;rule&quot;:&quot;rules.APP_VULNERABILITIES&quot;}");
  });

  test("shows a rule key this app does not know yet as it came", () => {
    result = answer([{ ...finding, ruleKey: "SCREEN_SHARING" }]);
    const html = render();

    expect(html).toContain("rule:{&quot;rule&quot;:&quot;SCREEN_SHARING&quot;}");
    expect(html).not.toContain("rules.SCREEN_SHARING");
  });

  test("links each finding to its Kazan ticket in a new tab without an opener", () => {
    result = answer([finding, { ...finding, ticketKey: "OPS/7", title: "Firewall off" }]);
    const html = render();

    expect(html).toContain('href="https://kazan.test/ticket/OPS-42"');
    expect(html).toContain('href="https://kazan.test/ticket/OPS%2F7"');
    expect(html).toContain('target="_blank"');
    expect(html).toContain('rel="noopener noreferrer"');
  });

  test("an enrolled Mac without open findings says so", () => {
    result = answer([]);
    const html = render();

    expect(html).toContain("empty");
    expect(html).not.toContain("notChecked");
    expect(html).not.toContain("<a ");
  });

  test.each(["PENDING", "UNENROLLED"] as const)(
    "a %s Mac without open findings is not said to pass its rules",
    (status) => {
      result = answer([]);
      const html = render(status);

      expect(html).toContain("notChecked");
      expect(html).not.toContain("empty");
    }
  );

  test("a Mac that is not enrolled still lists its open findings", () => {
    const html = render("UNENROLLED");

    expect(html).toContain(finding.title);
    expect(html).not.toContain("notChecked");
  });

  test("shows the loading outline while the findings load", () => {
    result = { isLoading: true, isError: false, refetch: () => undefined };

    expect(render()).toContain('aria-busy="true"');
  });

  test("a failed read offers a retry instead of an empty list", () => {
    result = { isLoading: false, isError: true, refetch: () => undefined };
    const html = render();

    expect(html).toContain("load-error");
    expect(html).not.toContain("empty");
  });
});
