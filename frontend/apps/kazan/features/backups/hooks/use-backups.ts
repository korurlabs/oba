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
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import {
  createBackupSource,
  deleteBackupSource,
  listAzureConnections,
  listBackupRuns,
  listBackupSources,
  syncBackupSource,
} from "../api";
import { backupErrorKey, isBackupSourceNotFound } from "../lib/backup-errors";
import { backupStatusTone } from "../lib/backup-status";
import type { BackupRunListParams, BackupSourceListParams, BackupSourceRequest } from "../schemas";
import { BACKUP_KEYS } from "./query-keys";

export { BACKUP_KEYS };

/** The organization the backup keys are scoped to: the reader's default one. */
export function useBackupOrganizationId(): string | undefined {
  const { data: meResponse } = useGetMe();
  return meResponse?.data?.defaultOrganizationId ?? undefined;
}

/**
 * The organization's backup sources in the order the server sorted them.
 * While another sort loads, the previous list stays on screen.
 */
export function useBackupSources(params: BackupSourceListParams) {
  const orgId = useBackupOrganizationId();
  return useQuery({
    queryKey: BACKUP_KEYS.sources(orgId ?? "", params),
    queryFn: () => listBackupSources(params),
    enabled: !!orgId,
    placeholderData: keepPreviousData,
  });
}

/**
 * One page of backup runs. While the next page, filter or sort loads, the
 * previous page stays on screen instead of a blank table.
 */
export function useBackupRuns(params: BackupRunListParams) {
  const orgId = useBackupOrganizationId();
  return useQuery({
    queryKey: BACKUP_KEYS.runs(orgId ?? "", params),
    queryFn: () => listBackupRuns(params),
    enabled: !!orgId,
    placeholderData: keepPreviousData,
  });
}

/** The Azure connections the add dialog offers; fetched only while it is open. */
export function useAzureConnections(enabled: boolean) {
  const orgId = useBackupOrganizationId();
  return useQuery({
    queryKey: BACKUP_KEYS.azureConnections(orgId ?? ""),
    queryFn: () => listAzureConnections(),
    enabled: enabled && !!orgId,
  });
}

/*
 * Every write changes the sources and can change the runs, so each one
 * refreshes the organization's whole backup root. Error toasts name a known
 * refusal in the app's words and fall back to the server's message for
 * anything else. A source that is gone also leaves the list.
 */

function invalidateBackups(queryClient: QueryClient, orgId: string | undefined) {
  if (!orgId) return Promise.resolve();
  return queryClient.invalidateQueries({ queryKey: BACKUP_KEYS.all(orgId) });
}

/**
 * Adds a source. The dialog shows a refusal itself, next to the form, so
 * this hook shows no error toast.
 */
export function useCreateBackupSource() {
  const queryClient = useQueryClient();
  const orgId = useBackupOrganizationId();
  const t = useTranslations("backupRuns");

  return useMutation({
    mutationFn: (data: BackupSourceRequest) => createBackupSource(data),
    onSuccess: (response) => {
      toast.success(t("toast.created", { name: response.data?.name ?? "" }));
      void invalidateBackups(queryClient, orgId);
    },
  });
}

export function useSyncBackupSource() {
  const queryClient = useQueryClient();
  const orgId = useBackupOrganizationId();
  const t = useTranslations("backupRuns");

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
      return invalidateBackups(queryClient, orgId);
    },
    onError: (error: Error) => {
      const key = backupErrorKey(error);
      toast.error(key ? t(`errors.${key}`) : error.message || t("toast.syncError"));
      if (isBackupSourceNotFound(error)) void invalidateBackups(queryClient, orgId);
    },
  });
}

export function useDeleteBackupSource() {
  const queryClient = useQueryClient();
  const orgId = useBackupOrganizationId();
  const t = useTranslations("backupRuns");

  return useMutation({
    mutationFn: (sourceId: string) => deleteBackupSource(sourceId),
    onSuccess: () => {
      toast.success(t("toast.deleted"));
      void invalidateBackups(queryClient, orgId);
    },
    onError: (error: Error) => {
      const key = backupErrorKey(error);
      toast.error(key ? t(`errors.${key}`) : error.message || t("toast.deleteError"));
      if (isBackupSourceNotFound(error)) void invalidateBackups(queryClient, orgId);
    },
  });
}
