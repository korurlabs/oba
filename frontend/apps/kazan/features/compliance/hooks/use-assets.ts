"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { useQueryStates } from "nuqs";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { createAsset, deleteAsset, listAssets, updateAsset } from "../api";
import type { AssetListParams, AssetRequest } from "../schemas";
import { ASSET_KEYS, RISK_KEYS } from "./query-keys";
import { assetFilterParams } from "./register-filter-params";

export { ASSET_KEYS };

/** The search, filters, sort and open detail of the Assets page, from the URL. */
export function useAssetFilterParams() {
  return useQueryStates(assetFilterParams);
}

/** The organization's assets, filtered and sorted on the server. */
export function useAssets(params: AssetListParams) {
  return useQuery({
    queryKey: ASSET_KEYS.list(params),
    queryFn: () => listAssets(params),
  });
}

/** Every asset by key, for the pickers and filters that link risks to assets. */
export function useAllAssets() {
  return useAssets({ sortBy: "key", sortDirection: "asc" });
}

/*
 * A risk shows the name and criticality of its assets, so an asset write
 * refreshes the risks as well. A failure is reported with the server's own
 * message.
 */

function invalidateAssetsAndRisks(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: ASSET_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
  ]);
}

export function useSaveAsset() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.assets");

  return useMutation({
    mutationFn: ({ assetId, data }: { assetId?: string; data: AssetRequest }) =>
      assetId ? updateAsset(assetId, data) : createAsset(data),
    onSuccess: (_data, { assetId }) => {
      toast.success(assetId ? t("toast.updated") : t("toast.created"));
      return invalidateAssetsAndRisks(queryClient);
    },
    onError: (error: Error) => toast.error(error.message || t("toast.saveError")),
  });
}

export function useDeleteAsset() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.assets");

  return useMutation({
    mutationFn: (assetId: string) => deleteAsset(assetId),
    onSuccess: () => {
      toast.success(t("toast.deleted"));
      return invalidateAssetsAndRisks(queryClient);
    },
    onError: (error: Error) => toast.error(error.message || t("toast.deleteError")),
  });
}
