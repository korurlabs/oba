import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { SelectOption } from "@oba/shared/features/form";
import type { ApiResponse } from "@oba/shared/schema";
import { assetPickerParams } from "../lib/asset-inventory";
import type { AssetListResponse } from "../schemas";
import { makeAsset } from "../testing/make-asset";
import { ASSET_KEYS } from "./query-keys";
import { useAssetPicker } from "./use-asset-picker";

// A static render runs no fetch, so the picker reads the pages put in the
// cache: the page of the current (empty) search and one of an earlier search.
const ok = (data: AssetListResponse[]): ApiResponse<AssetListResponse[]> => ({
  success: true,
  message: "ok",
  data,
});

const shown = makeAsset({ id: "shown", key: "KAST-01", name: "Cluster" });
const searchedBefore = makeAsset({ id: "earlier", key: "KAST-09", name: "Key vault" });

function cache(): QueryClient {
  const queryClient = new QueryClient();
  queryClient.setQueryData(ASSET_KEYS.list(assetPickerParams("")), ok([shown]));
  queryClient.setQueryData(ASSET_KEYS.list(assetPickerParams("vault")), ok([searchedBefore]));
  return queryClient;
}

function optionsOf(props: Parameters<typeof useAssetPicker>[0]): SelectOption[] {
  let options: SelectOption[] = [];
  function Probe() {
    options = useAssetPicker(props).options;
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={cache()}>
      <Probe />
    </QueryClientProvider>
  );
  return options;
}

describe("useAssetPicker", () => {
  test("offers the page of the current search", () => {
    expect(optionsOf({ selectedIds: [] })).toEqual([
      { value: "shown", label: "KAST-01 · Cluster" },
    ]);
  });

  test("a picked asset off the page keeps its label from the known options or an earlier page", () => {
    const known = [{ value: "linked", label: "KAST-04 · Backups" }];
    expect(optionsOf({ selectedIds: ["earlier", "linked", "shown"], known })).toEqual([
      { value: "earlier", label: "KAST-09 · Key vault" },
      { value: "linked", label: "KAST-04 · Backups" },
      { value: "shown", label: "KAST-01 · Cluster" },
    ]);
  });

  test("never offers an excluded asset", () => {
    expect(optionsOf({ selectedIds: [], excludeIds: ["shown"] })).toEqual([]);
  });
});
