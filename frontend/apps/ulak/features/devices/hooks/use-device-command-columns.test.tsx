import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { ColumnDef } from "@tanstack/react-table";
import type { DeviceCommand } from "../schemas";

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

const { useDeviceCommandColumns } = await import("./use-device-command-columns");

const command: DeviceCommand = {
  id: "cmd-1",
  requestType: "SECURITY_INFO",
  status: "ERROR",
  requestedBy: { id: "user-1", firstName: "Ada", lastName: "Lovelace", email: "ada@example.com" },
  createdAt: "2026-12-20T09:00:00Z",
  sentAt: "2026-12-20T09:01:00Z",
  completedAt: null,
  errorReported: true,
};

type Columns = ColumnDef<DeviceCommand, unknown>[];
type CellFn = (context: { row: { original: DeviceCommand } }) => ReactNode;

function cell(id: string, row: DeviceCommand): string {
  let columns: Columns = [];
  function Probe() {
    columns = useDeviceCommandColumns({
      sortBy: "createdAt",
      sortDirection: "desc",
      onSort: () => undefined,
    });
    return null;
  }
  renderToStaticMarkup(<Probe />);
  const render = columns.find((candidate) => candidate.id === id)?.cell as CellFn;
  return renderToStaticMarkup(<>{render({ row: { original: row } })}</>);
}

describe("useDeviceCommandColumns", () => {
  test("names the command and its status, and flags an error the Mac reported", () => {
    expect(cell("requestType", command)).toContain("commands.types.SECURITY_INFO");
    expect(cell("status", command)).toContain("commands.statuses.ERROR");
    expect(cell("status", command)).toContain("commands.errorReported");
    expect(cell("status", { ...command, errorReported: false })).not.toContain(
      "commands.errorReported"
    );
  });

  test("names the requester, or Ulak for a command it queued on its own", () => {
    expect(cell("requestedBy", command)).toContain("Ada Lovelace");
    expect(cell("requestedBy", { ...command, requestedBy: null })).toContain(
      "commands.requestedBySystem"
    );
  });

  test("shows each time in the viewer's zone and a dash for one not reached", () => {
    expect(cell("sentAt", command)).toContain("at(2026-12-20T09:01:00Z)");
    expect(cell("completedAt", command)).toContain("-");
    expect(cell("completedAt", command)).not.toContain("at(");
  });
});
