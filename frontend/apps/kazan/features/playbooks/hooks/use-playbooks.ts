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
  createPlaybook,
  deletePlaybook,
  getPlaybook,
  listPlaybooks,
  updatePlaybook,
} from "../api";
import { playbookErrorKey, playbookUsage, type PlaybookUsage } from "../lib/playbook-errors";
import type { PlaybookCreateRequest, PlaybookListParams, PlaybookUpdateRequest } from "../schemas";
import { PLAYBOOK_KEYS } from "./query-keys";

export { PLAYBOOK_KEYS };

/**
 * The organization's playbooks. While a new search or sort loads, the
 * previous list stays on screen instead of a blank table. `enabled` lets a
 * picker wait until it is shown.
 */
export function usePlaybooks(params: PlaybookListParams, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: PLAYBOOK_KEYS.list(params),
    queryFn: () => listPlaybooks(params),
    placeholderData: keepPreviousData,
    enabled: options?.enabled ?? true,
  });
}

/** One playbook with its runbooks, by runbook number, and the version an edit sends back. */
export function usePlaybook(playbookId: string | undefined) {
  return useQuery({
    queryKey: PLAYBOOK_KEYS.detail(playbookId ?? ""),
    queryFn: () => getPlaybook(playbookId ?? ""),
    enabled: !!playbookId,
  });
}

/*
 * Every write can change a row's title, runbook count or place in a sorted list,
 * so each one refreshes every loaded list. Error toasts name a known refusal
 * (gone, changed meanwhile, runbook gone, role too low, invalid field) in the
 * app's words and fall back to the server's message for anything else. A
 * playbook that is gone, or was changed by someone else, is read again, so
 * the page shows what the server holds.
 */

function invalidatePlaybookLists(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: PLAYBOOK_KEYS.lists() });
}

type PlaybookToastKey = "toast.saveError" | "toast.deleteError";

function usePlaybookErrorToast() {
  const queryClient = useQueryClient();
  const t = useTranslations("playbooks");

  return (error: Error, fallbackKey: PlaybookToastKey, playbookId?: string) => {
    const key = playbookErrorKey(error);
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
    if (key === "notFound" || key === "versionOutdated") {
      void invalidatePlaybookLists(queryClient);
      if (playbookId) {
        void queryClient.invalidateQueries({ queryKey: PLAYBOOK_KEYS.detail(playbookId) });
      }
    }
  };
}

export function useCreatePlaybook() {
  const queryClient = useQueryClient();
  const t = useTranslations("playbooks");
  const showError = usePlaybookErrorToast();

  return useMutation({
    mutationFn: (data: PlaybookCreateRequest) => createPlaybook(data),
    onSuccess: (response) => {
      toast.success(t("toast.created", { key: response.data?.key ?? "" }));
      if (response.data) {
        queryClient.setQueryData(PLAYBOOK_KEYS.detail(response.data.id), response);
      }
      void invalidatePlaybookLists(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

export function useUpdatePlaybook() {
  const queryClient = useQueryClient();
  const t = useTranslations("playbooks");
  const showError = usePlaybookErrorToast();

  return useMutation({
    mutationFn: ({ playbookId, data }: { playbookId: string; data: PlaybookUpdateRequest }) =>
      updatePlaybook(playbookId, data),
    onSuccess: (response, { playbookId }) => {
      toast.success(t("toast.updated"));
      // The answer is the stored playbook with its new version, so the next
      // edit starts from it without another read.
      queryClient.setQueryData(PLAYBOOK_KEYS.detail(playbookId), response);
      void invalidatePlaybookLists(queryClient);
    },
    onError: (error: Error, { playbookId }) => showError(error, "toast.saveError", playbookId),
  });
}

interface DeletePlaybookOptions {
  /**
   * Called instead of the error toast when open tickets or alert routes
   * still use the playbook, with their keys, so the dialog can name them.
   */
  onRefusedInUse?: (usage: PlaybookUsage) => void;
}

export function useDeletePlaybook(options?: DeletePlaybookOptions) {
  const queryClient = useQueryClient();
  const t = useTranslations("playbooks");
  const showError = usePlaybookErrorToast();
  const onRefusedInUse = options?.onRefusedInUse;

  return useMutation({
    mutationFn: (playbookId: string) => deletePlaybook(playbookId),
    onSuccess: (_, playbookId) => {
      toast.success(t("toast.deleted"));
      queryClient.removeQueries({ queryKey: PLAYBOOK_KEYS.detail(playbookId) });
      void invalidatePlaybookLists(queryClient);
    },
    onError: (error: Error, playbookId) => {
      if (onRefusedInUse && playbookErrorKey(error) === "inUse") {
        onRefusedInUse(playbookUsage(error));
        return;
      }
      showError(error, "toast.deleteError", playbookId);
    },
  });
}
