import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import type { Evidence } from "../schemas";
import { useEvidenceColumns } from "./use-evidence-columns";

const TODAY = "2026-12-06";

function makeEvidence(overrides: Partial<Evidence> = {}): Evidence {
  return {
    id: "e-1",
    key: "KEV-07",
    number: 7,
    title: "Restore test",
    description: null,
    type: "PULL_REQUEST",
    pullRequestId: "pr-1",
    ticketId: null,
    backupRunId: null,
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
function columnsFor(canManage: boolean): ColumnDef<Evidence, unknown>[] {
  let captured: ColumnDef<Evidence, unknown>[] = [];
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

function cellMarkup(id: string, evidence: Evidence): string {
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

  test("a pull request opens the app's own pull request page, never an outside link", () => {
    const html = cellMarkup("source", makeEvidence());
    expect(html).toContain('href="/pull-requests"');
    expect(html).toContain(en.compliance.evidence.source.pullRequest);
    expect(html).not.toContain("http");
  });

  test("a ticket is named by its kind, and a missing source shows a dash", () => {
    const ticket = makeEvidence({ type: "TICKET", pullRequestId: null, ticketId: "t-1" });
    expect(cellMarkup("source", ticket)).toContain(en.compliance.evidence.source.ticket);
    const missing = makeEvidence({ pullRequestId: null });
    expect(cellMarkup("source", missing)).not.toContain("<a");
  });

  test("an expired evidence item says so in words, not only in colour", () => {
    const expired = cellMarkup("validUntil", makeEvidence({ validUntil: "2026-12-01" }));
    expect(expired).toContain("text-destructive");
    expect(expired).toContain(`(${en.compliance.evidence.expired})`);
    const valid = cellMarkup("validUntil", makeEvidence({ validUntil: "2027-01-01" }));
    expect(valid).not.toContain("text-destructive");
  });
});
