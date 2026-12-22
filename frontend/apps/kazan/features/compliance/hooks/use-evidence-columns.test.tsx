import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import { NO_VALUE } from "../lib/display";
import type { EvidenceListResponse } from "../schemas";
import { useEvidenceColumns } from "./use-evidence-columns";

const TODAY = "2026-12-06";

function makeEvidence(overrides: Partial<EvidenceListResponse> = {}): EvidenceListResponse {
  return {
    id: "e-1",
    key: "KEVD-07",
    number: 7,
    title: "Restore test",
    description: null,
    type: "PULL_REQUEST",
    pullRequestId: "pr-1",
    pullRequestTitle: "Rotate deploy key",
    pullRequestNumber: 123,
    pullRequestRepository: "korurlabs/oba",
    ticketId: null,
    ticketKey: null,
    ticketTitle: null,
    backupRunId: null,
    backupRunName: null,
    backupRunCompletedAt: null,
    collectedAt: "2026-11-01",
    collectedById: null,
    collectedByFirstName: null,
    collectedByLastName: null,
    validUntil: null,
    controls: [],
    updatedById: null,
    updatedByFirstName: null,
    updatedByLastName: null,
    createdAt: "2026-11-25T08:30:00Z",
    updatedAt: "2026-11-25T08:30:00Z",
    ...overrides,
  };
}

function wrap(children: ReactNode) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
}

/** Reads the columns the hook builds. */
function columnsFor(canManage: boolean): ColumnDef<EvidenceListResponse, unknown>[] {
  let captured: ColumnDef<EvidenceListResponse, unknown>[] = [];
  function Probe() {
    captured = useEvidenceColumns({
      canManage,
      today: TODAY,
      onEdit: () => undefined,
      onDelete: () => undefined,
    });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(id: string, evidence: EvidenceListResponse): string {
  const column = columnsFor(false).find((candidate) => candidate.id === id);
  if (!column || typeof column.cell !== "function") throw new Error(`no cell for ${id}`);
  const render = column.cell as (context: unknown) => ReactNode;
  function Cell() {
    return <>{render({ row: { original: evidence } })}</>;
  }
  return renderToStaticMarkup(wrap(<Cell />));
}

describe("useEvidenceColumns", () => {
  test("only an admin gets the actions column", () => {
    const ids = ["key", "title", "type", "source", "collectedAt", "validUntil", "controls"];
    expect(columnsFor(false).map((column) => column.id)).toEqual(ids);
    expect(columnsFor(true).map((column) => column.id)).toEqual([...ids, "actions"]);
  });

  test("a pull request reads owner/name #number title and opens on GitHub without the opener", () => {
    const html = cellMarkup("source", makeEvidence());
    expect(html).toContain("korurlabs/oba #123 Rotate deploy key");
    expect(html).toContain('href="https://github.com/korurlabs/oba/pull/123"');
    expect(html).toContain('rel="noopener noreferrer"');
    expect(html).toContain('target="_blank"');
  });

  test("a pull request without its repository or number opens the app's channel", () => {
    const html = cellMarkup("source", makeEvidence({ pullRequestNumber: null }));
    expect(html).toContain('href="/pull-requests"');
    expect(html).toContain("korurlabs/oba Rotate deploy key");
    expect(html).not.toContain("github.com");
  });

  test("a repository that is not owner/name never becomes a link off GitHub", () => {
    const html = cellMarkup(
      "source",
      makeEvidence({ pullRequestRepository: "evil.example/x/../y", pullRequestId: null })
    );
    expect(html).not.toContain("<a");
  });

  test("a ticket reads key and title and opens the ticket page by its key", () => {
    const html = cellMarkup(
      "source",
      makeEvidence({
        type: "TICKET",
        pullRequestId: null,
        ticketId: "t-1",
        ticketKey: "OPS-42",
        ticketTitle: "Rotate keys",
      })
    );
    expect(html).toContain("OPS-42 Rotate keys");
    expect(html).toContain('href="/ticket/OPS-42"');
  });

  test("a drill reads its drill ticket's key and title and opens the ticket page", () => {
    const html = cellMarkup(
      "source",
      makeEvidence({
        type: "DRILL",
        pullRequestId: null,
        ticketId: "t-7",
        ticketKey: "OPS-7",
        ticketTitle: "Restore drill",
      })
    );
    expect(html).toContain("OPS-7 Restore drill");
    expect(html).toContain('href="/ticket/OPS-7"');
  });

  test("a backup run reads its name and completion time", () => {
    const html = cellMarkup(
      "source",
      makeEvidence({
        type: "BACKUP_RUN",
        pullRequestId: null,
        backupRunId: "b-1",
        backupRunName: "nightly-db",
        backupRunCompletedAt: "2026-12-05T02:00:00Z",
      })
    );
    expect(html).toContain("nightly-db");
    expect(html).toContain("2026");
  });

  test("a device check names its source and offers an admin delete but no edit", () => {
    const device = makeEvidence({
      type: "DEVICE_POSTURE",
      pullRequestId: null,
      pullRequestTitle: null,
      pullRequestNumber: null,
      pullRequestRepository: null,
    });
    expect(cellMarkup("source", device)).toContain(en.compliance.evidence.source.devicePosture);
    const actions = columnsFor(true).find((column) => column.id === "actions");
    if (!actions || typeof actions.cell !== "function") throw new Error("no actions cell");
    const render = actions.cell as (context: unknown) => ReactNode;
    function Cell() {
      return <>{render({ row: { original: device } })}</>;
    }
    const html = renderToStaticMarkup(wrap(<Cell />));
    expect(html).toContain(`aria-label="Delete`);
    expect(html).not.toContain(`aria-label="Edit`);
  });

  test("a source whose display fields are all null shows the dash", () => {
    const html = cellMarkup(
      "source",
      makeEvidence({
        pullRequestTitle: null,
        pullRequestNumber: null,
        pullRequestRepository: null,
      })
    );
    expect(html).toContain(NO_VALUE);
    expect(html).not.toContain("<a");
  });

  test("an expired evidence item says so in words, not only in colour", () => {
    const expired = cellMarkup("validUntil", makeEvidence({ validUntil: "2026-12-01" }));
    expect(expired).toContain("text-destructive");
    expect(expired).toContain(`(${en.compliance.evidence.expired})`);
    const valid = cellMarkup("validUntil", makeEvidence({ validUntil: "2027-01-01" }));
    expect(valid).not.toContain("text-destructive");
  });
});
