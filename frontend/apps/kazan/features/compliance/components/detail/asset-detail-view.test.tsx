import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import { NO_VALUE } from "../../lib/display";
import type { AssetListResponse } from "../../schemas";
import { makeAsset } from "../../testing/make-asset";

// The asset read, its parts, the review mutation, the viewer, the router and
// the edit dialog are replaced, so the page renders the asset it is given.
const actualAssets = { ...(await import("../../hooks/use-assets")) };
const actualDiscovery = { ...(await import("../../hooks/use-discovery")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualDialog = { ...(await import("../asset-dialog")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
let asset: AssetListResponse = makeAsset();
const loaded = () => ({
  data: { success: true, message: "ok", data: asset },
  isPending: false,
  isError: false,
  isFetching: false,
  error: null,
  refetch: () => undefined,
});
mock.module("../../hooks/use-assets", () => ({
  ...actualAssets,
  useAssetByKey: () => ({ ...loaded(), data: { success: true, message: "ok", data: [asset] } }),
  useAssetDetail: loaded,
  useAssetParts: () => ({ ...loaded(), data: { success: true, message: "ok", data: [] } }),
}));
mock.module("../../hooks/use-discovery", () => ({
  ...actualDiscovery,
  useReviewAssets: () => ({ isPending: false, mutate: () => undefined }),
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: undefined }),
}));
mock.module("../asset-dialog", () => ({ ...actualDialog, AssetDialog: () => null }));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined, replace: () => undefined }),
  usePathname: () => "/compliance/assets/KAST-07",
  Link: ({ children, href }: { children: ReactNode; href: string }) => (
    <a href={String(href)}>{children}</a>
  ),
}));
afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("../../hooks/use-assets", () => actualAssets);
  mock.module("../../hooks/use-discovery", () => actualDiscovery);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("../asset-dialog", () => actualDialog);
});

const { AssetDetailView } = await import("./asset-detail-view");

function render(shown: AssetListResponse): string {
  asset = shown;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
      <AssetDetailView assetRef="KAST-07" />
    </NextIntlClientProvider>
  );
}

describe("AssetDetailView owner", () => {
  test("shows the owner by name with their positions", () => {
    const html = render(makeAsset({ ownerPositions: ["CTO", "DPO"] }));
    expect(html).toContain("Ada Lovelace");
    expect(html).toContain(en.compliance.assets.columns.position);
    expect(html).toContain("CTO, DPO");
  });

  test("an asset without an owner shows a dash for the owner and the position", () => {
    const dashes = (html: string) => html.split(NO_VALUE).length - 1;
    const owned = render(makeAsset());
    const unowned = render(makeAsset({ owner: null, ownerPositions: [] }));
    expect(unowned).not.toContain("Ada Lovelace");
    expect(dashes(unowned)).toBe(dashes(owned) + 2);
  });
});

describe("AssetDetailView supplier", () => {
  test("links the supplier to its relation in Otak, in a new tab", () => {
    const html = render(makeAsset({ supplier: { id: "rel-1", name: "Microsoft" } }));
    expect(html).toContain(en.compliance.assets.columns.supplier);
    expect(html).toContain("Microsoft");
    expect(html).toMatch(/href="[^"]*\/relations\/rel-1"/);
    expect(html).toContain('target="_blank"');
    expect(html).toContain('rel="noopener noreferrer"');
  });

  test("an asset without a supplier shows a dash", () => {
    const dashes = (html: string) => html.split(NO_VALUE).length - 1;
    const supplied = render(makeAsset({ supplier: { id: "rel-1", name: "Microsoft" } }));
    const unsupplied = render(makeAsset());
    expect(unsupplied).not.toContain("/relations/");
    expect(dashes(unsupplied)).toBe(dashes(supplied) + 1);
  });
});
