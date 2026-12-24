import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import { renderToStaticMarkup } from "react-dom/server";
import type { Pagination } from "@oba/shared/schema";
import type { DeviceListItem, DeviceQueryRequest } from "../schemas";

// The list hook, the members hook, the Apple credential banner, the columns and the table are replaced: the table prints
// its rows or its empty state, and the query the tab built is recorded.
type ListResult = {
  data?: { data: DeviceListItem[]; pagination?: Pagination };
  isLoading: boolean;
  isError: boolean;
  refetch: () => void;
};

let list: ListResult;
let members: { data?: { data: unknown[] }; isError: boolean };
let lastQuery: DeviceQueryRequest | undefined;
let complianceCalls: (readonly string[])[] = [];

const actualIntl = { ...(await import("next-intl")) };
const actualDevices = { ...(await import("../hooks/use-devices")) };
const actualColumns = { ...(await import("../hooks/use-device-columns")) };
const actualFindings = { ...(await import("../hooks/use-device-findings")) };
const actualMembers = {
  ...(await import("@/features/organizations/hooks/use-organization-members")),
};
const actualFilterPopover = { ...(await import("@oba/ui/sky/filter-popover")) };
const actualTable = { ...(await import("@/components/data-table")) };
const actualBanner = { ...(await import("./apple-credential-banner")) };
const actualLoadError = {
  ...(await import("@/features/organizations/components/organization-load-error")),
};

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("../hooks/use-devices", () => ({
  ...actualDevices,
  useDevices: (_organizationId: string, query: DeviceQueryRequest) => {
    lastQuery = query;
    return list;
  },
}));
// The compliance hook records the ids it is asked for, so the test reads that
// the page asks once for all its Macs.
mock.module("../hooks/use-device-findings", () => ({
  ...actualFindings,
  useDeviceCompliance: (_organizationId: string, deviceIds: readonly string[]) => {
    complianceCalls.push(deviceIds);
    return { data: undefined, isLoading: false, isError: false };
  },
}));
mock.module("../hooks/use-device-columns", () => ({
  ...actualColumns,
  useDeviceColumns: () => [],
}));
mock.module("@/features/organizations/hooks/use-organization-members", () => ({
  ...actualMembers,
  useOrganizationMembers: () => members,
}));
// The popover prints each category's error, which it shows above the options.
mock.module("@oba/ui/sky/filter-popover", () => ({
  ...actualFilterPopover,
  FilterPopover: ({ categories }: { categories: { key: string; error?: string | null }[] }) => (
    <>
      {categories.map((category) =>
        category.error ? (
          <p key={category.key}>{`${category.key}-error:${category.error}`}</p>
        ) : null
      )}
    </>
  ),
}));
mock.module("@/components/data-table", () => ({
  ...actualTable,
  DataTable: ({
    data,
    isLoading,
    emptyMessage,
  }: {
    data: DeviceListItem[];
    isLoading: boolean;
    emptyMessage: ReactNode;
  }) => {
    if (isLoading) return <p>table-loading</p>;
    if (data.length === 0) return <>{emptyMessage}</>;
    return <p>{`rows:${data.map((row) => row.serialNumber).join(",")}`}</p>;
  },
}));
mock.module("@/features/organizations/components/organization-load-error", () => ({
  ...actualLoadError,
  OrganizationLoadError: () => <p>load-error</p>,
}));

mock.module("./apple-credential-banner", () => ({
  ...actualBanner,
  AppleCredentialBanner: () => null,
}));

afterAll(() => {
  mock.module("./apple-credential-banner", () => actualBanner);
  mock.module("next-intl", () => actualIntl);
  mock.module("../hooks/use-devices", () => actualDevices);
  mock.module("../hooks/use-device-columns", () => actualColumns);
  mock.module("../hooks/use-device-findings", () => actualFindings);
  mock.module("@/features/organizations/hooks/use-organization-members", () => actualMembers);
  mock.module("@/components/data-table", () => actualTable);
  mock.module("@oba/ui/sky/filter-popover", () => actualFilterPopover);
  mock.module("@/features/organizations/components/organization-load-error", () => actualLoadError);
});

const { DevicesTab } = await import("./devices-tab");

const device: DeviceListItem = {
  id: "dev-1",
  serialNumber: "C02XG2JHJG5J",
  name: null,
  model: null,
  osVersion: null,
  owner: null,
  suggestedOwnerEmail: null,
  status: "PENDING",
  lastCheckInAt: null,
  fileVaultKeyMissing: false,
  update: null,
};

const twoPages: Pagination = {
  totalElements: 30,
  totalPages: 2,
  currentPage: 1,
  pageSize: 25,
  first: true,
  last: false,
  empty: false,
};

function render(searchParams = ""): string {
  return renderToStaticMarkup(
    <NuqsTestingAdapter searchParams={searchParams}>
      <DevicesTab organizationId="org-1" />
    </NuqsTestingAdapter>
  );
}

beforeEach(() => {
  list = { data: { data: [device] }, isLoading: false, isError: false, refetch: () => undefined };
  lastQuery = undefined;
  complianceCalls = [];
  members = { data: { data: [] }, isError: false };
});

describe("DevicesTab", () => {
  test("lists the devices with the search and the filter", () => {
    const html = render();

    expect(html).toContain("rows:C02XG2JHJG5J");
    expect(html).toContain("searchLabel");
  });

  test("asks for the compliance of every Mac on the page in one request", () => {
    list = {
      data: { data: [device, { ...device, id: "dev-2", serialNumber: "C02B" }] },
      isLoading: false,
      isError: false,
      refetch: () => undefined,
    };
    render();

    expect(complianceCalls).toEqual([["dev-1", "dev-2"]]);
  });

  test("asks the server for the page, sort and filters of the URL", () => {
    render("?search=C02&status=ENROLLED&owner=user-1&page=2&sortBy=model&sortDirection=desc");

    expect(lastQuery).toEqual({
      page: 2,
      amount: 25,
      sortBy: "model",
      sortDirection: "desc",
      search: "C02",
      status: "ENROLLED",
      ownerUserId: "user-1",
    });
  });

  test("shows the loading outline while the first page loads", () => {
    list = { isLoading: true, isError: false, refetch: () => undefined };

    expect(render()).toContain("table-loading");
  });

  test("an empty organization explains where Macs come from", () => {
    list = { data: { data: [] }, isLoading: false, isError: false, refetch: () => undefined };

    expect(render()).toContain("emptyDescription");
  });

  test("a filter that hides every Mac offers to clear it", () => {
    list = { data: { data: [] }, isLoading: false, isError: false, refetch: () => undefined };

    const html = render("?status=UNENROLLED");

    expect(html).toContain("filteredTitle");
    expect(html).toContain("clearFilters");
  });

  test("a failed first load shows the retry error, a failed refetch keeps the rows", () => {
    list = { isLoading: false, isError: true, refetch: () => undefined };
    expect(render()).toContain("load-error");

    list = { data: { data: [device] }, isLoading: false, isError: true, refetch: () => undefined };
    expect(render()).toContain("rows:C02XG2JHJG5J");
  });

  test("a failed members load says so in the owner filter, a failed refetch does not", () => {
    expect(render()).not.toContain("owner-error");

    members = { isError: true };
    expect(render()).toContain("owner-error:ownersLoadError");

    members = { data: { data: [] }, isError: true };
    expect(render()).not.toContain("owner-error");
  });

  test("shows the pages only when there is more than one", () => {
    expect(render()).not.toContain("pagination.label");

    list = { ...list, data: { data: [device], pagination: twoPages } };
    expect(render()).toContain("pagination.label");
  });
});
