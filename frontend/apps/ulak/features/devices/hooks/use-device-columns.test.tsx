import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactElement, ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { ColumnDef } from "@tanstack/react-table";
import type { DeviceCompliance, DeviceListItem, DeviceSortBy, SortDirection } from "../schemas";
import type { DeviceComplianceState } from "./use-device-columns";

const actualIntl = { ...(await import("next-intl")) };
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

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

// The locale-aware link needs the app's router; a plain anchor shows its target.
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children }: { href: string; children: ReactNode }) => (
    <a href={href}>{children}</a>
  ),
}));

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("next-intl", () => actualIntl);
  mock.module("@oba/shared/i18n/use-date-format", () => actualDateFormat);
});

const { useDeviceColumns } = await import("./use-device-columns");

const device: DeviceListItem = {
  id: "dev-1",
  serialNumber: "C02XG2JHJG5J",
  name: "Design MacBook",
  model: "Mac14,2",
  osVersion: "15.2",
  owner: { id: "user-1", firstName: "Ada", lastName: "Lovelace", email: "ada@example.com" },
  suggestedOwnerEmail: "ada@example.com",
  status: "ENROLLED",
  lastCheckInAt: "2026-12-20T09:15:00Z",
  fileVaultKeyMissing: false,
  update: null,
};

type Columns = ColumnDef<DeviceListItem, unknown>[];
type CellFn = (context: { row: { original: DeviceListItem } }) => ReactNode;
type HeaderFn = () => ReactElement<{ field: DeviceSortBy; sortBy: DeviceSortBy }>;

const NO_COMPLIANCE: DeviceComplianceState = {
  byDevice: undefined,
  isLoading: false,
  isError: false,
};

function columnsFor(
  sortBy: DeviceSortBy = "serialNumber",
  sortDirection: SortDirection = "asc",
  compliance: DeviceComplianceState = NO_COMPLIANCE
): Columns {
  let columns: Columns = [];
  function Probe() {
    columns = useDeviceColumns({ sortBy, sortDirection, onSort: () => undefined, compliance });
    return null;
  }
  renderToStaticMarkup(<Probe />);
  return columns;
}

function cell(
  id: string,
  row: DeviceListItem,
  compliance: DeviceComplianceState = NO_COMPLIANCE
): string {
  const column = columnsFor("serialNumber", "asc", compliance).find(
    (candidate) => candidate.id === id
  );
  const render = column?.cell as CellFn;
  return renderToStaticMarkup(<>{render({ row: { original: row } })}</>);
}

describe("useDeviceColumns", () => {
  test("shows serial, name, owner, model, macOS, status, update, compliance and last check-in in that order", () => {
    expect(columnsFor().map((column) => column.id)).toEqual([
      "serialNumber",
      "name",
      "owner",
      "model",
      "osVersion",
      "status",
      "update",
      "compliance",
      "lastCheckInAt",
    ]);
  });

  test("every column but the owner, the update and the compliance sorts, and the sorted one is marked", () => {
    const columns = columnsFor("model");
    const sortable = columns.filter((column) => typeof column.header === "function");

    expect(sortable.map((column) => column.id)).not.toContain("owner");
    expect(sortable.map((column) => column.id)).not.toContain("update");
    expect(sortable.map((column) => column.id)).not.toContain("compliance");
    expect(sortable).toHaveLength(6);
    const model = columns.find((column) => column.id === "model");
    expect(renderToStaticMarkup((model?.header as HeaderFn)())).toContain('aria-pressed="true"');
    const serial = columns.find((column) => column.id === "serialNumber");
    expect(renderToStaticMarkup((serial?.header as HeaderFn)())).toContain('aria-pressed="false"');
  });

  test("the sorted column's label names its direction, the others offer to sort", () => {
    const headerOf = (columns: Columns, id: string) =>
      renderToStaticMarkup((columns.find((column) => column.id === id)?.header as HeaderFn)());

    expect(headerOf(columnsFor("model", "asc"), "model")).toContain(
      'aria-label="sortedAscending:{&quot;column&quot;:&quot;columns.model&quot;}"'
    );
    expect(headerOf(columnsFor("model", "desc"), "model")).toContain(
      'aria-label="sortedDescending:{&quot;column&quot;:&quot;columns.model&quot;}"'
    );
    expect(headerOf(columnsFor("model", "desc"), "name")).toContain(
      'aria-label="sortBy:{&quot;column&quot;:&quot;columns.name&quot;}"'
    );
  });

  test("an assigned owner shows the name and the email", () => {
    const html = cell("owner", device);

    expect(html).toContain("Ada Lovelace");
    expect(html).toContain("ada@example.com");
  });

  test("without an owner the reported email is a suggestion, and without either it is unassigned", () => {
    expect(cell("owner", { ...device, owner: null })).toContain(
      "suggestedOwner:{&quot;email&quot;:&quot;ada@example.com&quot;}"
    );
    expect(cell("owner", { ...device, owner: null, suggestedOwnerEmail: null })).toContain(
      "unassigned"
    );
  });

  test("the serial number links to the device page", () => {
    expect(cell("serialNumber", device)).toContain('href="/devices/dev-1"');
  });

  test("the status reads as its label", () => {
    expect(cell("status", device)).toContain("statuses.ENROLLED");
    expect(cell("status", { ...device, status: "PENDING" })).toContain("statuses.PENDING");
  });

  test("a Mac with FileVault on and no recovery key in Ulak is marked beside its status", () => {
    expect(cell("status", { ...device, fileVaultKeyMissing: true })).toContain(
      "fileVaultKeyMissing.badge"
    );
    expect(cell("status", device)).not.toContain("fileVaultKeyMissing.badge");
    expect(cell("status", { ...device, fileVaultKeyMissing: null })).not.toContain(
      "fileVaultKeyMissing.badge"
    );
  });

  test("the last check-in is formatted for the viewer, and a Mac that never checked in says so", () => {
    expect(cell("lastCheckInAt", device)).toContain("at(2026-12-20T09:15:00Z)");
    expect(cell("lastCheckInAt", { ...device, lastCheckInAt: null })).toContain("neverCheckedIn");
  });

  test("a value the Mac has not reported yet reads as not reported", () => {
    const fresh = { ...device, name: null, model: null, osVersion: null };

    expect(cell("name", fresh)).toContain("notReported");
    expect(cell("model", fresh)).toContain("notReported");
    expect(cell("osVersion", fresh)).toContain("notReported");
  });

  test("the update column gives one verdict per Mac", () => {
    const enforced = {
      installState: "none",
      pendingVersion: null,
      targetVersion: "26.2",
      deadlineDay: "2999-01-07",
      collectedAt: "2026-12-24T09:01:05Z",
    };

    expect(cell("update", device)).toContain(">unknown<");
    expect(cell("update", { ...device, osVersion: "26.2", update: enforced })).toContain(
      ">upToDate<"
    );
    expect(
      cell("update", {
        ...device,
        update: { ...enforced, installState: "installing", pendingVersion: "26.2" },
      })
    ).toContain("installing:{&quot;version&quot;:&quot;26.2&quot;}");
    expect(
      cell("update", {
        ...device,
        update: { ...enforced, installState: "downloading", pendingVersion: "26.2" },
      })
    ).toContain("downloading:{&quot;version&quot;:&quot;26.2&quot;}");
    expect(cell("update", { ...device, update: enforced })).toContain(">due:{");
    expect(
      cell("update", { ...device, update: { ...enforced, deadlineDay: "2020-01-07" } })
    ).toContain(">overdue<");
    const overdue = { ...enforced, deadlineDay: "2020-01-07" };
    expect(cell("update", { ...device, status: "UNENROLLED", update: overdue })).toContain(
      ">unenrolled<"
    );
    expect(cell("update", { ...device, status: "PENDING", update: overdue })).toContain(
      ">enrollmentPending<"
    );
  });

  describe("compliance", () => {
    const loaded = (rows: DeviceCompliance[]): DeviceComplianceState => ({
      byDevice: new Map(rows.map((row) => [row.deviceId, row])),
      isLoading: false,
      isError: false,
    });
    const finding = {
      ticketKey: "OPS-42",
      title: "Mac C02XG2JHJG5J fails the device rule FILEVAULT",
      ruleKey: "FILEVAULT",
      priority: "P1",
      openedAt: "2026-12-22T09:00:00Z",
    } as const;

    test("a managed Mac without open findings is compliant", () => {
      const html = cell(
        "compliance",
        device,
        loaded([{ deviceId: "dev-1", openFindingCount: 0, openFindings: [] }])
      );
      expect(html).toContain(">compliant<");
    });

    test("a managed Mac with open findings shows their count", () => {
      const html = cell(
        "compliance",
        device,
        loaded([{ deviceId: "dev-1", openFindingCount: 2, openFindings: [finding, finding] }])
      );
      expect(html).toContain("openFindings:{&quot;count&quot;:2}");
      expect(html).not.toContain(">compliant<");
    });

    test("a Mac still enrolling or no longer managed is never compliant", () => {
      const clean = loaded([{ deviceId: "dev-1", openFindingCount: 0, openFindings: [] }]);
      expect(cell("compliance", { ...device, status: "UNENROLLED" }, clean)).toContain(
        ">unenrolled<"
      );
      expect(cell("compliance", { ...device, status: "PENDING" }, clean)).toContain(
        ">enrollmentPending<"
      );
    });

    test("loading, a failed request and a Mac left out of the answer each say so", () => {
      expect(cell("compliance", device, { ...NO_COMPLIANCE, isLoading: true })).toContain(
        ">loading<"
      );
      expect(cell("compliance", device, { ...NO_COMPLIANCE, isError: true })).toContain(
        ">loadError<"
      );
      expect(cell("compliance", device, loaded([]))).toContain(">unknown<");
    });
  });
});
