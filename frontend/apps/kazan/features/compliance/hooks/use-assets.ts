"use client";

import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import type { ApiResponse } from "@oba/shared/schema";
import { createAsset, deleteAsset, getAsset, listAssets, updateAsset } from "../api";
import { showStaleToast } from "../lib/control-error-toast";
import { isInventoryAsset } from "../lib/asset-inventory";
import { assetDeleteRiskKeys, assetErrorKey } from "../lib/register-errors";
import {
  ASSET_PAGE_SIZE_MAX,
  AssetSortBy,
  SortDirection,
  type AssetCreateRequest,
  type AssetListParams,
  type AssetListResponse,
  type AssetUpdateRequest,
} from "../schemas";
import { ASSET_KEYS, RISK_KEYS } from "./query-keys";

export { ASSET_KEYS };

/** One stale-save toast at a time, however often the user retries the save. */
const ASSET_STALE_TOAST_ID = "compliance-asset-stale";

/**
 * One page of the organization's assets, filtered and sorted on the server.
 * While the next page or filter loads, the previous page stays on screen
 * instead of a blank table.
 */
export function useAssets(params: AssetListParams, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: ASSET_KEYS.list(params),
    queryFn: () => listAssets(params),
    placeholderData: keepPreviousData,
    enabled: options?.enabled ?? true,
  });
}

/** One asset as read by id; idle while there is no id. */
export function useAssetDetail(
  assetId: string | null | undefined,
  options?: { enabled?: boolean }
) {
  return useQuery({
    queryKey: ASSET_KEYS.detail(assetId ?? ""),
    queryFn: () => getAsset(assetId ?? ""),
    enabled: !!assetId && (options?.enabled ?? true),
  });
}

/**
 * Every page of the asset list by key, kept to the inventory (manual assets
 * and discovered ones taken into scope): the only assets a risk may link to.
 * The pages after the first are read in parallel once the total is known.
 */
async function listInventoryAssets(): Promise<ApiResponse<AssetListResponse[]>> {
  const pageParams = (page: number): AssetListParams => ({
    page,
    amount: ASSET_PAGE_SIZE_MAX,
    sortBy: AssetSortBy.key,
    sortDirection: SortDirection.asc,
  });
  const first = await listAssets(pageParams(1));
  const totalPages = first.pagination?.totalPages ?? 1;
  const rest: Promise<ApiResponse<AssetListResponse[]>>[] = [];
  for (let page = 2; page <= totalPages; page++) rest.push(listAssets(pageParams(page)));
  const rows: AssetListResponse[] = [...(first.data ?? [])];
  for (const response of await Promise.all(rest)) rows.push(...(response.data ?? []));
  return { ...first, data: rows.filter(isInventoryAsset) };
}

/** The organization's inventory assets by key, for the pickers and filters that link risks to assets. */
export function useAssetInventory(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: ASSET_KEYS.inventory(),
    queryFn: listInventoryAssets,
    enabled: options?.enabled ?? true,
  });
}

/*
 * A risk shows the name and criticality of its assets, so an asset write
 * refreshes the risks as well. Known refusals are named in the app's words;
 * anything else falls back to the server's message. A save refused as stale
 * refetches the asset at once, so the open dialog refills with the version
 * someone else stored.
 */

function invalidateAssetsAndRisks(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: ASSET_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
  ]);
}

function useAssetErrorToast() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.assets");
  const tCompliance = useTranslations("compliance");
  return (error: Error, fallbackKey: "toast.saveError" | "toast.deleteError") => {
    const key = assetErrorKey(error);
    if (key === "stale") {
      const reload = () => void queryClient.invalidateQueries({ queryKey: ASSET_KEYS.all });
      showStaleToast({
        id: ASSET_STALE_TOAST_ID,
        message: t("errors.stale"),
        reloadLabel: tCompliance("toast.reload"),
        reload,
      });
      reload();
      return;
    }
    if (key === "hasRisks") {
      toast.error(t("errors.hasRisks", { keys: assetDeleteRiskKeys(error).join(", ") }));
      return;
    }
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
    if (key === "notFound") void invalidateAssetsAndRisks(queryClient);
  };
}

export function useCreateAsset() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.assets");
  const showError = useAssetErrorToast();

  return useMutation({
    mutationFn: (data: AssetCreateRequest) => createAsset(data),
    onSuccess: () => {
      toast.success(t("toast.created"));
      return invalidateAssetsAndRisks(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

export function useUpdateAsset() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.assets");
  const showError = useAssetErrorToast();

  return useMutation({
    mutationFn: ({ assetId, data }: { assetId: string; data: AssetUpdateRequest }) =>
      updateAsset(assetId, data),
    onSuccess: () => {
      toast.success(t("toast.updated"));
      return invalidateAssetsAndRisks(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

interface DeleteAssetOptions {
  /**
   * Takes the refusal of an asset that risks still hold, with their keys,
   * so the caller can offer to retire the asset in place of the toast.
   */
  onRefusedForRisks?: (riskKeys: string[]) => void;
}

export function useDeleteAsset(options?: DeleteAssetOptions) {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.assets");
  const showError = useAssetErrorToast();
  const onRefusedForRisks = options?.onRefusedForRisks;

  return useMutation({
    mutationFn: (assetId: string) => deleteAsset(assetId),
    onSuccess: (_, assetId) => {
      toast.success(t("toast.deleted"));
      queryClient.removeQueries({ queryKey: ASSET_KEYS.detail(assetId) });
      return invalidateAssetsAndRisks(queryClient);
    },
    onError: (error: Error) => {
      if (onRefusedForRisks && assetErrorKey(error) === "hasRisks") {
        onRefusedForRisks(assetDeleteRiskKeys(error));
        return;
      }
      showError(error, "toast.deleteError");
    },
  });
}
