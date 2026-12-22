import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { ColumnDef } from "@tanstack/react-table";
import type { DeviceProfileStatus } from "../schemas";

const actualIntl = { ...(await import("next-intl")) };
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string, values?: Record<string, unknown>) =>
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

const { useDeviceProfileColumns } = await import("./use-device-profile-columns");

const profile: DeviceProfileStatus = {
  profileId: "prof-1",
  identifier: "com.example.firewall",
  displayName: "Firewall",
  version: 3,
  state: "OUTDATED",
  installStatus: "INSTALL_PENDING",
  installedVersion: 2,
  reportedAt: "2026-12-22T09:00:00Z",
};

type Columns = ColumnDef<DeviceProfileStatus, unknown>[];
type CellFn = (context: { row: { original: DeviceProfileStatus } }) => ReactNode;

function cell(id: string, row: DeviceProfileStatus): string {
  let columns: Columns = [];
  function Probe() {
    columns = useDeviceProfileColumns();
    return null;
  }
  renderToStaticMarkup(<Probe />);
  const render = columns.find((candidate) => candidate.id === id)?.cell as CellFn;
  return renderToStaticMarkup(<>{render({ row: { original: row } })}</>);
}

describe("useDeviceProfileColumns", () => {
  test("names the profile with its identifier and its state", () => {
    expect(cell("displayName", profile)).toContain("Firewall");
    expect(cell("displayName", profile)).toContain("com.example.firewall");
    expect(cell("state", profile)).toContain("profiles.states.OUTDATED");
  });

  test("reads the confirmed version against the current one", () => {
    expect(cell("version", profile)).toContain("profiles.versionInstalled");
    expect(cell("version", { ...profile, installedVersion: 3 })).toContain(
      "profiles.versionCurrent"
    );
  });

  test("calls a profile not installed only when the Mac's report lacks it", () => {
    expect(cell("version", { ...profile, state: "MISSING", installedVersion: null })).toContain(
      "profiles.versionNotInstalled"
    );
  });

  test("calls a missing profile not installed whatever version was confirmed before", () => {
    for (const installedVersion of [3, 2]) {
      const label = cell("version", { ...profile, state: "MISSING", installedVersion });
      expect(label).toContain("profiles.versionNotInstalled");
      expect(label).not.toContain("profiles.versionCurrent");
      expect(label).not.toContain("profiles.versionInstalled");
    }
  });

  test("reads an unconfirmed version neutrally while the profile may be on the Mac", () => {
    for (const state of ["OUTDATED", "NOT_REPORTED"] as const) {
      const label = cell("version", { ...profile, state, installedVersion: null });
      expect(label).toContain("profiles.versionNotConfirmed");
      expect(label).not.toContain("profiles.versionNotInstalled");
    }
  });

  test("shows the last install action and the report time, or a dash before either", () => {
    expect(cell("installStatus", profile)).toContain("profiles.installStatuses.INSTALL_PENDING");
    expect(cell("reportedAt", profile)).toContain("at(2026-12-22T09:00:00Z)");
    const unreported = { ...profile, installStatus: null, reportedAt: null };
    expect(cell("installStatus", unreported)).toContain("-");
    expect(cell("reportedAt", unreported)).not.toContain("at(");
  });
});
