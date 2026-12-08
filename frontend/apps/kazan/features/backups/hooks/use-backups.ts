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
  createBackupSource,
  createBackupVault,
  deleteBackupSource,
  getBackupSource,
  listAzureConnections,
  listBackupRuns,
  listBackupSources,
  syncBackupSource,
} from "../api";
import { backupErrorKey, isBackupSourceNotFound } from "../lib/backup-errors";
import { backupStatusTone } from "../lib/backup-status";
import type {
  BackupRunListParams,
  BackupSourceListParams,
  BackupSourceRequest,
  BackupVaultCreateRequest,
} from "../schemas";
import { BACKUP_KEYS } from "./query-keys";

export { BACKUP_KEYS };

/**
 * The organization's backup sources in the order the server sorted them.
 * While another sort loads, the previous list stays on screen.
 */
export function useBackupSources(params: BackupSourceListParams) {
  return useQuery({
    queryKey: BACKUP_KEYS.sources(params),
    queryFn: () => listBackupSources(params),
    placeholderData: keepPreviousData,
  });
}

/**
 * One source with its protection settings and containers, for the detail
 * page. Waits while the id is not known yet.
 */
export function useBackupSource(sourceId: string | null | undefined) {
  return useQuery({
    queryKey: BACKUP_KEYS.source(sourceId ?? ""),
    queryFn: () => getBackupSource(sourceId ?? ""),
    enabled: !!sourceId,
  });
}

/**
 * One page of backup runs. While the next page, filter or sort loads, the
 * previous page stays on screen instead of a blank table.
 */
export function useBackupRuns(params: BackupRunListParams) {
  return useQuery({
    queryKey: BACKUP_KEYS.runs(params),
    queryFn: () => listBackupRuns(params),
    placeholderData: keepPreviousData,
  });
}

/** The Azure connections the add dialog offers; fetched only while it is open. */
export function useAzureConnections(enabled: boolean) {
  return useQuery({
    queryKey: BACKUP_KEYS.azureConnections,
    queryFn: () => listAzureConnections(),
    enabled,
  });
}

/*
 * Every write changes the sources and can change the runs, so each one
 * refreshes the whole backup root. Error toasts name a known refusal in the
 * app's words and fall back to the server's message for anything else. A
 * source that is gone also leaves the list.
 */

function invalidateBackups(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: BACKUP_KEYS.all });
}

function useBackupErrorToast() {
  const queryClient = useQueryClient();
  const t = useTranslations("backupRuns");

  return (error: Error, fallbackKey: "toast.syncError" | "toast.deleteError") => {
    const key = backupErrorKey(error);
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
    if (isBackupSourceNotFound(error)) {
      void invalidateBackups(queryClient);
    }
  };
}

/**
 * Adds a source. The dialog shows a refusal itself, next to the form, so
 * this hook shows no error toast.
 */
export function useCreateBackupSource() {
  const queryClient = useQueryClient();
  const t = useTranslations("backupRuns");

  return useMutation({
    mutationFn: (data: BackupSourceRequest) => createBackupSource(data),
    onSuccess: (response) => {
      toast.success(t("toast.created", { name: response.data?.name ?? "" }));
      void invalidateBackups(queryClient);
    },
  });
}

/**
 * Follows a backup vault. The toast names how many sources the call added,
 * or says that new ones appear at the next hourly check when it added none.
 * The dialog shows a refusal itself, next to the form, so this hook shows no
 * error toast.
 */
export function useCreateBackupVault() {
  const queryClient = useQueryClient();
  const t = useTranslations("backupRuns");

  return useMutation({
    mutationFn: (data: BackupVaultCreateRequest) => createBackupVault(data),
    onSuccess: (response) => {
      const vault = response.data;
      const count = vault?.sources.length ?? 0;
      const name = vault?.name ?? "";
      if (count > 0) toast.success(t("toast.vaultAdded", { count, vault: name }));
      else toast.info(t("toast.vaultAddedNone", { vault: name }));
      void invalidateBackups(queryClient);
    },
  });
}

export function useSyncBackupSource() {
  const queryClient = useQueryClient();
  const t = useTranslations("backupRuns");
  const showError = useBackupErrorToast();

  return useMutation({
    mutationFn: (sourceId: string) => syncBackupSource(sourceId),
    onSuccess: (response) => {
      const source = response.data;
      if (source) {
        const message = t("toast.synced", {
          name: source.name,
          status: t(`statuses.${source.status}`),
        });
        const tone = backupStatusTone(source.status);
        if (tone === "error") toast.error(message);
        else if (tone === "warning") toast.warning(message);
        else if (tone === "success") toast.success(message);
        else toast.info(message);
      }
      return invalidateBackups(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.syncError"),
  });
}

export function useDeleteBackupSource() {
  const queryClient = useQueryClient();
  const t = useTranslations("backupRuns");
  const showError = useBackupErrorToast();

  return useMutation({
    mutationFn: (sourceId: string) => deleteBackupSource(sourceId),
    onSuccess: (_, sourceId) => {
      toast.success(t("toast.deleted"));
      // Dropped first, so the refresh below does not ask for a source that is gone.
      queryClient.removeQueries({ queryKey: BACKUP_KEYS.source(sourceId) });
      void invalidateBackups(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.deleteError"),
  });
}
