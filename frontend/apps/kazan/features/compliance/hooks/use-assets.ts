"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { createAsset, deleteAsset, listAssets, updateAsset } from "../api";
import { assetDeleteRiskKeys, assetErrorKey } from "../lib/register-errors";
import {
  AssetSortBy,
  SortDirection,
  type AssetCreateRequest,
  type AssetListParams,
  type AssetUpdateRequest,
} from "../schemas";
import { ASSET_KEYS, RISK_KEYS } from "./query-keys";

export { ASSET_KEYS };

/** The organization's assets, filtered and sorted on the server. */
export function useAssets(params: AssetListParams, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: ASSET_KEYS.list(params),
    queryFn: () => listAssets(params),
    enabled: options?.enabled ?? true,
  });
}

/** Every asset by key, for the pickers and filters that link risks to assets. */
export function useAllAssets(options?: { enabled?: boolean }) {
  return useAssets({ sortBy: AssetSortBy.key, sortDirection: SortDirection.asc }, options);
}

/*
 * A risk shows the name and criticality of its assets, so an asset write
 * refreshes the risks as well. Known refusals are named in the app's words;
 * anything else falls back to the server's message.
 */

function invalidateAssetsAndRisks(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: ASSET_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
  ]);
}

function useAssetErrorToast() {
  const t = useTranslations("compliance.assets");
  return (error: Error, fallbackKey: "toast.saveError" | "toast.deleteError") => {
    const key = assetErrorKey(error);
    if (key === "hasRisks") {
      toast.error(t("errors.hasRisks", { keys: assetDeleteRiskKeys(error).join(", ") }));
      return;
    }
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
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
    onSuccess: () => {
      toast.success(t("toast.deleted"));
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
