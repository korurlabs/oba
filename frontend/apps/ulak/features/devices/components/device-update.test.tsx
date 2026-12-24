import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { DeviceStatus, type DeviceUpdate as DeviceUpdateState } from "../schemas";

const actualIntl = { ...(await import("next-intl")) };
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useLocale: () => "en",
  useTranslations: () => (key: string, values?: Record<string, string>) =>
    values ? `${key}:${JSON.stringify(values)}` : key,
}));
mock.module("@oba/shared/i18n/use-date-format", () => ({
  ...actualDateFormat,
  useDateFormat: () => ({ formatDateTime: (value: string) => `at(${value})` }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("@oba/shared/i18n/use-date-format", () => actualDateFormat);
});

const { DeviceUpdate } = await import("./device-update");

const update: DeviceUpdateState = {
  installState: "downloading",
  pendingVersion: "26.2",
  targetVersion: "26.2",
  deadlineDay: "2027-01-07",
  collectedAt: "2026-12-24T09:01:05Z",
};

const render = (
  value: DeviceUpdateState | null,
  osVersion: string | null = "15.7",
  status: DeviceStatus = DeviceStatus.ENROLLED
) => renderToStaticMarkup(<DeviceUpdate update={value} osVersion={osVersion} status={status} />);

/** The markup of the description that follows one term. */
function valueOf(html: string, term: string): string {
  const start = html.indexOf(`>${term}</dt>`);
  return html.slice(start, html.indexOf("</dd>", start));
}

describe("DeviceUpdate", () => {
  test("shows the verdict, the install state and both versions", () => {
    const html = render(update);

    expect(valueOf(html, "state")).toContain("downloading:{&quot;version&quot;:&quot;26.2&quot;}");
    expect(valueOf(html, "installState")).toContain("<dd>installStates.downloading");
    expect(valueOf(html, "pendingVersion")).toContain("26.2");
    expect(valueOf(html, "targetVersion")).toContain("26.2");
  });

  test("says installing only once the Mac installs, not while it downloads", () => {
    const html = render({ ...update, installState: "installing" });

    expect(valueOf(html, "state")).toContain("installing:{&quot;version&quot;:&quot;26.2&quot;}");
    expect(valueOf(html, "state")).not.toContain("downloading");
  });

  test("a Mac no longer managed reads as such instead of busy, due or overdue", () => {
    const html = render(update, "15.7", DeviceStatus.UNENROLLED);

    expect(valueOf(html, "state")).toContain(">unenrolled<");
    expect(valueOf(html, "state")).not.toContain("downloading");
  });

  test("shows the deadline as the same calendar day for every viewer", () => {
    expect(valueOf(render(update), "deadline")).toContain("Jan 7, 2027");
  });

  test("shows when Ulak read the report, in the viewer's zone", () => {
    expect(valueOf(render(update), "collectedAt")).toContain("at(2026-12-24T09:01:05Z)");
  });

  test("passes an install state it has no name for on as Apple wrote it", () => {
    expect(valueOf(render({ ...update, installState: "scheduled" }), "installState")).toContain(
      "<dd>scheduled"
    );
  });

  test("says what is missing instead of leaving a value empty", () => {
    const html = render({
      installState: null,
      pendingVersion: null,
      targetVersion: null,
      deadlineDay: null,
      collectedAt: null,
    });

    expect(valueOf(html, "state")).toContain(">unknown<");
    expect(valueOf(html, "installState")).toContain(">notReportedValue<");
    expect(valueOf(html, "pendingVersion")).toContain(">none<");
    expect(valueOf(html, "targetVersion")).toContain(">notEnforced<");
    expect(valueOf(html, "deadline")).toContain(">notEnforced<");
    expect(valueOf(html, "collectedAt")).toContain(">notReportedValue<");
  });

  test("before any report and without enforcement the section says so", () => {
    const html = render(null);

    expect(html).toContain(">notReported<");
    expect(html).not.toContain("<dl");
  });
});
