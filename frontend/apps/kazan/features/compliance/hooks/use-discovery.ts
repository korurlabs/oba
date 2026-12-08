"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { listAssets, listDiscoverySources, reviewAssets, syncDiscovery } from "../api";
import { showStaleToast } from "../lib/control-error-toast";
import {
  assetReviewErrorKey,
  discoverySyncErrorKey,
  retryAfterSeconds,
  syncCooldownMessage,
} from "../lib/discovery-errors";
import {
  AssetDiscoveryStatus,
  AssetSortBy,
  SortDirection,
  type AssetListParams,
  type AssetReviewRequest,
} from "../schemas";
import { ASSET_KEYS, DISCOVERY_KEYS } from "./query-keys";

export { DISCOVERY_KEYS };

/** One stale-review toast at a time, however often the reviewer retries. */
const REVIEW_STALE_TOAST_ID = "compliance-asset-review-stale";
/** One refused-sync toast at a time, however often the admin presses Sync now. */
const SYNC_REFUSED_TOAST_ID = "compliance-discovery-sync-refused";

/** The sync state of each discovery source set up for the organization. */
export function useDiscoverySources(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: DISCOVERY_KEYS.sources(),
    queryFn: listDiscoverySources,
    enabled: options?.enabled ?? true,
  });
}

/** One row of the new finds: its total is the count, and the row is never shown. */
export const NEW_FIND_COUNT_PARAMS: AssetListParams = {
  page: 1,
  amount: 1,
  discoveryStatus: AssetDiscoveryStatus.NEW,
  sortBy: AssetSortBy.key,
  sortDirection: SortDirection.asc,
};

/**
 * The number of finds waiting for review, for the badge of the finds tab.
 * Read as an asset list, so every review, sync and asset write refreshes it.
 */
export function useNewFindCount() {
  const query = useQuery({
    queryKey: ASSET_KEYS.list(NEW_FIND_COUNT_PARAMS),
    queryFn: () => listAssets(NEW_FIND_COUNT_PARAMS),
  });
  return { count: query.data?.pagination?.totalElements ?? 0, query };
}

/*
 * A review or a sync changes which assets are new, in the inventory or
 * missing, so both refresh every asset list, the pickers and the source
 * counts.
 */

function invalidateAssetsAndSources(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: ASSET_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: DISCOVERY_KEYS.all }),
  ]);
}

/**
 * Reviews the selected finds, all or nothing. A review refused as stale
 * refetches the lists at once, so the selection holds the versions someone
 * else stored and the reviewer can send it again.
 */
export function useReviewAssets() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.assets.review");
  const tCompliance = useTranslations("compliance");

  return useMutation({
    mutationFn: (data: AssetReviewRequest) => reviewAssets(data),
    onSuccess: (response) => {
      toast.success(t("toast.reviewed", { count: response.data?.length ?? 0 }));
      return invalidateAssetsAndSources(queryClient);
    },
    onError: (error: Error) => {
      const key = assetReviewErrorKey(error);
      if (key === "stale") {
        const reload = () => void invalidateAssetsAndSources(queryClient);
        showStaleToast({
          id: REVIEW_STALE_TOAST_ID,
          message: t("errors.stale"),
          reloadLabel: tCompliance("toast.reload"),
          reload,
        });
        reload();
        return;
      }
      toast.error(key ? t(`errors.${key}`) : error.message || t("toast.error"));
      if (key === "notDiscovered" || key === "parentNotFound") {
        void invalidateAssetsAndSources(queryClient);
      }
    },
  });
}

/**
 * Syncs every source now. The answer holds the new states, so they replace
 * the cached ones before the lists refetch. A sync refused because every
 * source ran a few minutes ago says when to try again, from `Retry-After`.
 */
export function useSyncDiscovery() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.assets.discovery");

  return useMutation({
    mutationFn: syncDiscovery,
    onSuccess: (response) => {
      const sources = response.data ?? [];
      queryClient.setQueryData(DISCOVERY_KEYS.sources(), response);
      if (sources.some((source) => source.lastError !== null)) {
        toast.warning(t("toast.syncedWithErrors"));
      } else {
        toast.success(t("toast.synced"));
      }
      return invalidateAssetsAndSources(queryClient);
    },
    onError: (error: Error) => {
      const key = discoverySyncErrorKey(error);
      if (key === "cooldown") {
        const message = syncCooldownMessage(retryAfterSeconds(error));
        const text =
          message.key === "cooldownSeconds"
            ? t("errors.cooldownSeconds", { seconds: message.seconds })
            : message.key === "cooldownMinutes"
              ? t("errors.cooldownMinutes", { minutes: message.minutes })
              : t("errors.cooldown");
        toast.error(text, { id: SYNC_REFUSED_TOAST_ID });
        return;
      }
      if (key === "running") {
        toast.error(t("errors.running"), { id: SYNC_REFUSED_TOAST_ID });
        void queryClient.invalidateQueries({ queryKey: DISCOVERY_KEYS.all });
        return;
      }
      toast.error(key ? t(`errors.${key}`) : error.message || t("toast.syncError"));
    },
  });
}
