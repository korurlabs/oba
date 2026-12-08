import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import { NO_VALUE } from "../lib/display";
import type { LastSucceededBySource } from "../lib/asset-discovery";
import type { AssetListResponse, AssetTab } from "../schemas";
import { makeAsset } from "../testing/make-asset";
import { useAssetColumns } from "./use-asset-columns";

const assets = en.compliance.assets;

function wrap(children: ReactNode) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
}

/** The last complete Azure read: a find last seen before it is missing. */
const LAST_SUCCEEDED: LastSucceededBySource = new Map([["AZURE", "2026-12-07T05:00:00Z"]]);

/** Reads the columns the hook builds. */
function columnsFor(
  canManage: boolean,
  tab: AssetTab = "inventory"
): ColumnDef<AssetListResponse, unknown>[] {
  let captured: ColumnDef<AssetListResponse, unknown>[] = [];
  function Probe() {
    captured = useAssetColumns({
      tab,
      canManage,
      lastSucceeded: LAST_SUCCEEDED,
      onEdit: () => undefined,
      onDelete: () => undefined,
    });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(
  id: string,
  asset: AssetListResponse,
  canManage = false,
  tab: AssetTab = "inventory"
): string {
  const column = columnsFor(canManage, tab).find((candidate) => candidate.id === id);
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

  test("names the source, Manual for an asset added by hand", () => {
    expect(cellMarkup("source", makeAsset())).toContain(assets.sources.MANUAL);
    const find = cellMarkup("source", makeAsset({ source: "GITHUB", discoveryStatus: "IN_SCOPE" }));
    expect(find).toContain(assets.sources.GITHUB);
  });

  test("warns of an inventory asset its source no longer returns, or retired but still seen", () => {
    const azure = { source: "AZURE" as const, discoveryStatus: "IN_SCOPE" as const };
    const missing = cellMarkup(
      "source",
      makeAsset({ ...azure, lastSeenAt: "2026-12-03T05:00:00Z" })
    );
    expect(missing).toContain("Not seen since Dec 3, 2026");
    const seen = cellMarkup("source", makeAsset({ ...azure, lastSeenAt: "2026-12-07T05:00:00Z" }));
    expect(seen).not.toContain("Not seen since");
    const retired = cellMarkup(
      "source",
      makeAsset({ ...azure, status: "RETIRED", lastSeenAt: "2026-12-07T05:00:00Z" })
    );
    expect(retired).toContain(assets.discovery.retiredButSeen);
    expect(cellMarkup("source", makeAsset({ status: "RETIRED" }))).not.toContain(
      assets.discovery.retiredButSeen
    );
  });

  test("the finds tab shows the provider data and no row actions", () => {
    expect(columnsFor(true, "new").map((column) => column.id)).toEqual([
      "source",
      "resourceType",
      "name",
      "providerScope",
      "region",
      "firstSeenAt",
      "lastSeenAt",
      "discoveryStatus",
      "partOf",
    ]);
    const repository = makeAsset({
      source: "GITHUB",
      discoveryStatus: "LINKED",
      resourceType: "GITHUB_REPOSITORY",
      resourceName: "korurlabs/oba",
      key: null,
      partOfAssetKey: "KAST-02",
    });
    expect(cellMarkup("resourceType", repository, true, "new")).toContain(
      assets.resourceTypes.GITHUB_REPOSITORY
    );
    expect(cellMarkup("name", repository, true, "new")).toContain("korurlabs/oba");
    expect(cellMarkup("providerScope", repository, true, "new")).toContain("korurlabs");
    expect(cellMarkup("discoveryStatus", repository, true, "new")).toContain(
      assets.discoveryStatuses.LINKED
    );
    expect(cellMarkup("partOf", repository, true, "new")).toContain("KAST-02");
  });

  test("the finds tab marks a missing find in its last seen column", () => {
    const html = cellMarkup(
      "lastSeenAt",
      makeAsset({ source: "AZURE", discoveryStatus: "NEW", lastSeenAt: "2026-12-03T05:00:00Z" }),
      false,
      "new"
    );
    expect(html).toContain("Not seen since Dec 3, 2026");
  });
});
