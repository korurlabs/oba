import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import { NO_VALUE } from "../lib/display";
import type { AssetListResponse } from "../schemas";
import { useAssetColumns } from "./use-asset-columns";

const assets = en.compliance.assets;

function makeAsset(overrides: Partial<AssetListResponse> = {}): AssetListResponse {
  return {
    id: "asset-1",
    key: "KAST-07",
    number: 7,
    name: "Domain names",
    category: "INFRASTRUCTURE",
    ownerRole: "CTO",
    location: "Cloudflare",
    confidentiality: "LOW",
    integrity: "HIGH",
    availability: "HIGH",
    criticality: "HIGH",
    description: null,
    status: "ACTIVE",
    retirementReason: null,
    risks: [],
    controls: [],
    source: "MANUAL",
    discoveryStatus: null,
    resourceType: null,
    externalId: null,
    resourceName: null,
    subscriptionId: null,
    resourceGroup: null,
    region: null,
    tags: null,
    detail: null,
    firstSeenAt: null,
    lastSeenAt: null,
    partOfAssetId: null,
    partOfAssetKey: null,
    partOfAssetName: null,
    reviewNote: null,
    reviewedAt: null,
    reviewedById: null,
    reviewedByFirstName: null,
    reviewedByLastName: null,
    updatedById: null,
    updatedByFirstName: null,
    updatedByLastName: null,
    version: 0,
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
function columnsFor(canManage: boolean): ColumnDef<AssetListResponse, unknown>[] {
  let captured: ColumnDef<AssetListResponse, unknown>[] = [];
  function Probe() {
    captured = useAssetColumns({ canManage, onEdit: () => undefined, onDelete: () => undefined });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(id: string, asset: AssetListResponse, canManage = false): string {
  const column = columnsFor(canManage).find((candidate) => candidate.id === id);
  if (!column || typeof column.cell !== "function") throw new Error(`no cell for ${id}`);
  const render = column.cell as (context: unknown) => ReactNode;
  function Cell() {
    return <>{render({ row: { original: asset } })}</>;
  }
  return renderToStaticMarkup(wrap(<Cell />));
}

const IDS = ["key", "name", "category", "source", "ownerRole", "cia", "criticality", "status"];

describe("useAssetColumns", () => {
  test("a member gets no edit or delete controls; an admin gets the actions column", () => {
    expect(columnsFor(false).map((column) => column.id)).toEqual(IDS);
    expect(columnsFor(true).map((column) => column.id)).toEqual([...IDS, "actions"]);
  });

  test("the admin actions edit and delete the asset by its key", () => {
    const html = cellMarkup("actions", makeAsset(), true);
    expect(html).toContain(`aria-label="${assets.editTitle.replace("{key}", "KAST-07")}"`);
    expect(html).toContain(`aria-label="${assets.deleteTitle.replace("{key}", "KAST-07")}"`);
  });

  test("shows the category and the derived criticality, a dash while it is unset", () => {
    expect(cellMarkup("category", makeAsset())).toContain(assets.categories.INFRASTRUCTURE);
    expect(cellMarkup("criticality", makeAsset())).toContain(assets.cia.HIGH);
    expect(cellMarkup("criticality", makeAsset({ criticality: null }))).toContain(NO_VALUE);
  });

  test("a retired asset reads as retired", () => {
    const html = cellMarkup("status", makeAsset({ status: "RETIRED", retirementReason: "Moved" }));
    expect(html).toContain(assets.statuses.RETIRED);
    expect(html).toContain("border-dashed");
  });

  test("names the source, with the review state of a find", () => {
    expect(cellMarkup("source", makeAsset())).toContain(assets.sources.MANUAL);
    const find = cellMarkup(
      "source",
      makeAsset({ source: "GITHUB", discoveryStatus: "NEW", key: null, number: null })
    );
    expect(find).toContain(assets.sources.GITHUB);
    expect(find).toContain(assets.discoveryStatuses.NEW);
  });
});
