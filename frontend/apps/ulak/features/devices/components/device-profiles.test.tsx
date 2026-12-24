import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { DeviceProfileStatus } from "../schemas";

// The profile hook, the columns and the table are replaced: the table prints
// its rows or its empty state, so the test reads the section's states.
type ProfilesResult = {
  data?: { data: DeviceProfileStatus[] };
  isLoading: boolean;
  isError: boolean;
  refetch: () => void;
};

let result: ProfilesResult;

const actualIntl = { ...(await import("next-intl")) };
const actualHooks = { ...(await import("../hooks/use-device")) };
const actualColumns = { ...(await import("../hooks/use-device-profile-columns")) };
const actualTable = { ...(await import("@/components/data-table")) };
const actualLoadError = {
  ...(await import("@/features/organizations/components/organization-load-error")),
};

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("../hooks/use-device", () => ({
  ...actualHooks,
  useDeviceProfiles: () => result,
}));
mock.module("../hooks/use-device-profile-columns", () => ({
  ...actualColumns,
  useDeviceProfileColumns: () => [],
}));
mock.module("@/components/data-table", () => ({
  ...actualTable,
  DataTable: ({
    data,
    isLoading,
    emptyMessage,
  }: {
    data: DeviceProfileStatus[];
    isLoading: boolean;
    emptyMessage: ReactNode;
  }) => {
    if (isLoading) return <p>table-loading</p>;
    if (data.length === 0) return <>{emptyMessage}</>;
    return <p>{`rows:${data.map((row) => row.displayName).join(",")}`}</p>;
  },
}));
mock.module("@/features/organizations/components/organization-load-error", () => ({
  ...actualLoadError,
  OrganizationLoadError: () => <p>load-error</p>,
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("../hooks/use-device", () => actualHooks);
  mock.module("../hooks/use-device-profile-columns", () => actualColumns);
  mock.module("@/components/data-table", () => actualTable);
  mock.module("@/features/organizations/components/organization-load-error", () => actualLoadError);
});

const { DeviceProfiles } = await import("./device-profiles");

const profile: DeviceProfileStatus = {
  profileId: "prof-1",
  identifier: "com.example.firewall",
  displayName: "Firewall",
  version: 1,
  state: "MISSING",
  installStatus: null,
  installedVersion: null,
  reportedAt: "2026-12-22T09:00:00Z",
};

function render(): string {
  return renderToStaticMarkup(<DeviceProfiles organizationId="org-1" deviceId="dev-1" />);
}

beforeEach(() => {
  result = {
    data: { data: [profile] },
    isLoading: false,
    isError: false,
    refetch: () => undefined,
  };
});

describe("DeviceProfiles", () => {
  test("lists the Mac's profiles under the section title", () => {
    const html = render();

    expect(html).toContain("profiles.title");
    expect(html).toContain("rows:Firewall");
  });

  test("says so when the organization has no profiles", () => {
    result = { ...result, data: { data: [] } };

    expect(render()).toContain("profiles.emptyTitle");
  });

  test("offers a retry when the read fails", () => {
    result = { ...result, data: undefined, isError: true };

    const html = render();

    expect(html).toContain("load-error");
    expect(html).not.toContain("rows:");
  });
});
