import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { ColumnDef } from "@tanstack/react-table";
import type { DeviceCommand } from "../schemas";

const actualIntl = { ...(await import("next-intl")) };
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string, values?: Record<string, string | number>) =>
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
  errorCodes: [
    { errorDomain: "MCMDMErrorDomain", errorCode: 12021 },
    { errorDomain: "MCProfileErrorDomain", errorCode: 1009 },
  ],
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

  test("shows the first error code and how many follow, with the full list as its name", () => {
    const html = cell("errorCodes", command);
    expect(html).toContain(">MCMDMErrorDomain 12021<");
    expect(html).toContain("moreErrors:{&quot;count&quot;:1}");
    expect(html).toContain(
      'aria-label="errorList:{&quot;errors&quot;:&quot;MCMDMErrorDomain 12021, MCProfileErrorDomain 1009&quot;}"'
    );
  });

  test("shows a single error without a count, and a dash for none", () => {
    const single = cell("errorCodes", { ...command, errorCodes: command.errorCodes.slice(0, 1) });
    expect(single).toContain("MCMDMErrorDomain 12021");
    expect(single).not.toContain("moreErrors");

    const none = cell("errorCodes", { ...command, errorReported: false, errorCodes: [] });
    expect(none).toContain("-");
    expect(none).not.toContain("<button");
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
