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
import { createRunbook, deleteRunbook, getRunbook, listRunbooks, updateRunbook } from "../api";
import { runbookErrorKey, runbookUsage, type RunbookUsage } from "../lib/runbook-errors";
import type { RunbookCreateRequest, RunbookListParams, RunbookUpdateRequest } from "../schemas";
import { RUNBOOK_KEYS } from "./query-keys";

export { RUNBOOK_KEYS };

/**
 * The organization's runbooks. While a new search or sort loads, the
 * previous list stays on screen instead of a blank table.
 */
export function useRunbooks(params: RunbookListParams) {
  return useQuery({
    queryKey: RUNBOOK_KEYS.list(params),
    queryFn: () => listRunbooks(params),
    placeholderData: keepPreviousData,
  });
}

/** One runbook with its steps and the version an edit sends back. */
export function useRunbook(runbookId: string | undefined) {
  return useQuery({
    queryKey: RUNBOOK_KEYS.detail(runbookId ?? ""),
    queryFn: () => getRunbook(runbookId ?? ""),
    enabled: !!runbookId,
  });
}

/*
 * Every write can change a row's title, step count or place in the order, so
 * each one refreshes every loaded list. Error toasts name a known refusal
 * (gone, changed meanwhile, role too low, invalid field) in the app's words
 * and fall back to the server's message for anything else. A runbook that
 * is gone, or was changed by someone else, is read again, so the page shows
 * what the server holds.
 */

function invalidateRunbookLists(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: RUNBOOK_KEYS.lists() });
}

type RunbookToastKey = "toast.saveError" | "toast.deleteError";

function useRunbookErrorToast() {
  const queryClient = useQueryClient();
  const t = useTranslations("runbooks");

  return (error: Error, fallbackKey: RunbookToastKey, runbookId?: string) => {
    const key = runbookErrorKey(error);
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
    if (key === "notFound" || key === "versionOutdated") {
      void invalidateRunbookLists(queryClient);
      if (runbookId) {
        void queryClient.invalidateQueries({ queryKey: RUNBOOK_KEYS.detail(runbookId) });
      }
    }
  };
}

export function useCreateRunbook() {
  const queryClient = useQueryClient();
  const t = useTranslations("runbooks");
  const showError = useRunbookErrorToast();

  return useMutation({
    mutationFn: (data: RunbookCreateRequest) => createRunbook(data),
    onSuccess: (response) => {
      toast.success(t("toast.created", { key: response.data?.key ?? "" }));
      if (response.data) {
        queryClient.setQueryData(RUNBOOK_KEYS.detail(response.data.id), response);
      }
      void invalidateRunbookLists(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

export function useUpdateRunbook() {
  const queryClient = useQueryClient();
  const t = useTranslations("runbooks");
  const showError = useRunbookErrorToast();

  return useMutation({
    mutationFn: ({ runbookId, data }: { runbookId: string; data: RunbookUpdateRequest }) =>
      updateRunbook(runbookId, data),
    onSuccess: (response, { runbookId }) => {
      toast.success(t("toast.updated"));
      // The answer is the stored runbook with its new version, so the next
      // edit starts from it without another read.
      queryClient.setQueryData(RUNBOOK_KEYS.detail(runbookId), response);
      void invalidateRunbookLists(queryClient);
    },
    onError: (error: Error, { runbookId }) => showError(error, "toast.saveError", runbookId),
  });
}

interface DeleteRunbookOptions {
  /**
   * Called instead of the error toast when open drill tickets or
   * vulnerabilities still use the runbook, with their keys, so the dialog
   * can name them.
   */
  onRefusedInUse?: (usage: RunbookUsage) => void;
}

export function useDeleteRunbook(options?: DeleteRunbookOptions) {
  const queryClient = useQueryClient();
  const t = useTranslations("runbooks");
  const showError = useRunbookErrorToast();
  const onRefusedInUse = options?.onRefusedInUse;

  return useMutation({
    mutationFn: (runbookId: string) => deleteRunbook(runbookId),
    onSuccess: (_, runbookId) => {
      toast.success(t("toast.deleted"));
      queryClient.removeQueries({ queryKey: RUNBOOK_KEYS.detail(runbookId) });
      void invalidateRunbookLists(queryClient);
    },
    onError: (error: Error, runbookId) => {
      if (onRefusedInUse && runbookErrorKey(error) === "inUse") {
        onRefusedInUse(runbookUsage(error));
        return;
      }
      showError(error, "toast.deleteError", runbookId);
    },
  });
}
