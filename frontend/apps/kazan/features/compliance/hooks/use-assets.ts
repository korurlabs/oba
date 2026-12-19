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
import {
  createAsset,
  deleteAsset,
  getAsset,
  listAssets,
  listAssetSupplierCandidates,
  updateAsset,
} from "../api";
import { showStaleToast } from "../lib/control-error-toast";
import { assetByKeyParams } from "../lib/compliance-detail-params";
import { assetDeleteRiskKeys, assetErrorKey } from "../lib/register-errors";
import {
  ASSET_PAGE_SIZE_MAX,
  AssetSortBy,
  SortDirection,
  type AssetCreateRequest,
  type AssetListParams,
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

/** The suppliers an asset can name: the organization's supplier relations in Otak. */
export function useAssetSupplierCandidates(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: ASSET_KEYS.supplierCandidates(),
    queryFn: listAssetSupplierCandidates,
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
 * The asset with exactly this key, case ignored: a page of at most one row.
 * No previous page stands in while it loads, so one asset's page never shows
 * another asset for a moment. Idle while `enabled` is false, as for a page
 * addressed by id.
 */
export function useAssetByKey(key: string, options?: { enabled?: boolean }) {
  const params = assetByKeyParams(key);
  return useQuery({
    queryKey: ASSET_KEYS.list(params),
    queryFn: () => listAssets(params),
    enabled: options?.enabled ?? true,
  });
}

/** The first page of an asset's parts by name: the finds linked to it. */
export function assetPartsParams(assetId: string): AssetListParams {
  return {
    page: 1,
    amount: ASSET_PAGE_SIZE_MAX,
    partOfAssetId: assetId,
    sortBy: AssetSortBy.name,
    sortDirection: SortDirection.asc,
  };
}

/** The finds linked to an asset as its parts; idle while there is no id. */
export function useAssetParts(assetId: string | null | undefined, options?: { enabled?: boolean }) {
  const params = assetPartsParams(assetId ?? "");
  return useQuery({
    queryKey: ASSET_KEYS.list(params),
    queryFn: () => listAssets(params),
    enabled: !!assetId && (options?.enabled ?? true),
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
