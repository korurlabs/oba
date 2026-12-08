"use client";

import { useMemo, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import type { SelectOption } from "@oba/shared/features/form";
import type { ApiResponse } from "@oba/shared/schema";
import { assetOption, assetPickerParams } from "../lib/asset-inventory";
import type { AssetListResponse, AssetStatus } from "../schemas";
import { useAssets } from "./use-assets";
import { ASSET_KEYS } from "./query-keys";

/** Stable defaults, so the options are not rebuilt on every render. */
const NO_OPTIONS: readonly SelectOption[] = [];
const NO_IDS: readonly string[] = [];

interface AssetPickerOptions {
  /** The picked asset ids; each keeps its option while a search hides it. */
  selectedIds: readonly string[];
  /** Options already known for picked assets, such as the links of a saved risk. */
  known?: readonly SelectOption[];
  /** Assets never offered, such as the finds a review links. */
  excludeIds?: readonly string[];
  /** Keeps the assets of one status, as a parent of a find must be active. */
  status?: AssetStatus;
  enabled?: boolean;
}

/**
 * The options of an asset select. An organization's inventory may hold
 * hundreds of assets, so the server searches it and returns one page; the
 * select debounces the typed search before it reaches here. The select shows
 * only the label of an option it holds, so a picked asset the current page
 * lacks keeps its option: from the known options, else from any asset page
 * read before, which is where it was picked.
 */
export function useAssetPicker({
  selectedIds,
  known = NO_OPTIONS,
  excludeIds = NO_IDS,
  status,
  enabled = true,
}: AssetPickerOptions) {
  const queryClient = useQueryClient();
  const [search, setSearch] = useState("");
  const params = useMemo(() => assetPickerParams(search, status), [search, status]);
  const query = useAssets(params, { enabled });
  const page = query.data?.data;

  const options = useMemo((): SelectOption[] => {
    const excluded = new Set(excludeIds);
    const offered: SelectOption[] = [];
    for (const asset of page ?? []) {
      if (!excluded.has(asset.id)) offered.push(assetOption(asset));
    }
    const offeredIds = new Set(offered.map((option) => option.value));
    const missingIds = selectedIds.filter((id) => !offeredIds.has(id));
    if (missingIds.length === 0) return offered;

    const knownById = new Map<string, SelectOption>();
    for (const option of known) knownById.set(option.value, option);
    const cachedPages = queryClient.getQueriesData<ApiResponse<AssetListResponse[]>>({
      queryKey: ASSET_KEYS.lists(),
    });
    for (const [, response] of cachedPages) {
      for (const asset of response?.data ?? []) {
        if (!knownById.has(asset.id)) knownById.set(asset.id, assetOption(asset));
      }
    }
    const picked: SelectOption[] = [];
    for (const id of missingIds) {
      const option = knownById.get(id);
      if (option) picked.push(option);
    }
    return [...picked, ...offered];
  }, [page, selectedIds, known, excludeIds, queryClient]);

  return {
    options,
    onSearchChange: setSearch,
    isLoading: query.isFetching,
    /** The failed read, to show beside the select with a retry. */
    query,
  };
}
