"use client";

import {
  hashKey,
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from "@tanstack/react-query";
import { toast } from "sonner";
import { useCallback } from "react";
import { useTranslations } from "next-intl";
import {
  createControl,
  deleteControl,
  listControls,
  setControlOutcome,
  setControlStatus,
  updateControl,
} from "../api";
import { isControlNotFound } from "../lib/control-errors";
import { showControlErrorToast, type ControlErrorFallbackKey } from "../lib/control-error-toast";
import type {
  Control,
  ControlCreateRequest,
  ControlOutcome,
  ControlStatus,
  ControlUpdateRequest,
} from "../schemas";
import type { ApiResponse } from "@oba/shared/schema";
import { CONTROL_KEYS, COMPLIANCE_SCORE_KEYS } from "./query-keys";

export { CONTROL_KEYS };

/** The organization's controls, sorted by category, then number; `status` filters them. */
export function useControls(status?: ControlStatus) {
  return useQuery({
    queryKey: CONTROL_KEYS.list(status),
    queryFn: () => listControls(status ? { status } : undefined),
  });
}

/*
 * The server recalculates the score in the same transaction as a create,
 * delete, outcome, weight or category change, so those writes refresh the
 * score and trend with the list. A status change never affects the score and
 * refreshes only the list.
 *
 * Every write but create carries the version of the copy it was based on.
 * An update, outcome or status save answers with the saved control, which
 * goes into the cached lists at once, so a second quick save on the same
 * control sends the new version instead of being refused as stale while the
 * refetch is still on its way. Every successful write still refetches the
 * controls, for what the answer does not show (other controls, the score).
 *
 * Error toasts name a known refusal (duplicate name, control gone, not an
 * admin, invalid field, changed by someone else) in the app's words and fall
 * back to the server's message for anything else. A control that is gone
 * also leaves the list; a stale save offers a Reload action, which by
 * default refetches the controls.
 */

function invalidateControls(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: CONTROL_KEYS.all });
}

function invalidateControlsAndScore(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: CONTROL_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: COMPLIANCE_SCORE_KEYS.all }),
  ]);
}

/**
 * Replaces the saved control in every cached control list, keeping the list
 * order. A list filtered by another status drops it, since the control no
 * longer belongs there; the list of its new status gets it from the refetch.
 */
export function writeSavedControl(queryClient: QueryClient, saved: Control | undefined) {
  if (!saved) return;
  const belongsTo = new Set([
    hashKey(CONTROL_KEYS.list()),
    hashKey(CONTROL_KEYS.list(saved.status)),
  ]);
  const lists = queryClient.getQueriesData<ApiResponse<Control[]>>({ queryKey: CONTROL_KEYS.all });
  for (const [queryKey, response] of lists) {
    if (!Array.isArray(response?.data)) continue;
    const belongs = belongsTo.has(hashKey(queryKey));
    const next = belongs
      ? response.data.map((control) => (control.id === saved.id ? saved : control))
      : response.data.filter((control) => control.id !== saved.id);
    queryClient.setQueryData<ApiResponse<Control[]>>(queryKey, { ...response, data: next });
  }
}

/**
 * Fetches every control again and returns the latest copy of one, or
 * undefined when it is gone. Throws when the list cannot be read, so the
 * caller can say so instead of showing the old copy as the latest.
 */
export async function reloadControl(
  queryClient: QueryClient,
  controlId: string
): Promise<Control | undefined> {
  const response = await queryClient.fetchQuery({
    queryKey: CONTROL_KEYS.list(),
    queryFn: () => listControls(),
    staleTime: 0,
  });
  await invalidateControls(queryClient);
  return response.data?.find((control) => control.id === controlId);
}

/** `reloadControl` bound to the app's query cache. */
export function useReloadControl() {
  const queryClient = useQueryClient();
  return useCallback((controlId: string) => reloadControl(queryClient, controlId), [queryClient]);
}

interface ControlWriteOptions {
  /** Replaces the Reload action of a stale save, such as a dialog that refills its form. */
  onReload?: () => void;
}

function useControlErrorToast(options?: ControlWriteOptions) {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const onReload = options?.onReload;

  return (error: Error, fallbackKey: ControlErrorFallbackKey) => {
    showControlErrorToast(error, {
      t,
      fallbackKey,
      reload: onReload ?? (() => void invalidateControls(queryClient)),
    });
    if (isControlNotFound(error)) {
      void invalidateControlsAndScore(queryClient);
    }
  };
}

export function useCreateControl() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast();

  return useMutation({
    mutationFn: (data: ControlCreateRequest) => createControl(data),
    onSuccess: () => {
      toast.success(t("toast.created"));
      void invalidateControlsAndScore(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

/*
 * A full edit may change only texts or the status, which leaves the score as
 * it is; the score is refreshed anyway, because the client cannot tell which
 * fields the server counted as a scoring change.
 */
export function useUpdateControl(options?: ControlWriteOptions) {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast(options);

  return useMutation({
    mutationFn: ({ controlId, data }: { controlId: string; data: ControlUpdateRequest }) =>
      updateControl(controlId, data),
    onSuccess: (response) => {
      writeSavedControl(queryClient, response.data);
      toast.success(t("toast.updated"));
      void invalidateControlsAndScore(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

/** Sets the outcome and the status it implies; the score follows at once. */
export function useSetControlOutcome() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast();

  return useMutation({
    mutationFn: ({
      controlId,
      outcome,
      version,
    }: {
      controlId: string;
      outcome: ControlOutcome;
      version: number;
    }) => setControlOutcome(controlId, { outcome, version }),
    onSuccess: (response) => {
      writeSavedControl(queryClient, response.data);
      toast.success(t("toast.outcomeUpdated"));
      void invalidateControlsAndScore(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

/*
 * The saved control goes into the cached lists before the save settles, and
 * the save settles only once the refetch lands, so a card moved on the board
 * stays in its new column instead of flashing back.
 */
export function useSetControlStatus() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast();

  return useMutation({
    mutationFn: ({
      controlId,
      status,
      version,
    }: {
      controlId: string;
      status: ControlStatus;
      version: number;
    }) => setControlStatus(controlId, { status, version }),
    onSuccess: (response) => {
      writeSavedControl(queryClient, response.data);
      toast.success(t("toast.statusUpdated"));
      return invalidateControls(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

export function useDeleteControl() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast();

  return useMutation({
    mutationFn: (controlId: string) => deleteControl(controlId),
    onSuccess: () => {
      toast.success(t("toast.deleted"));
      void invalidateControlsAndScore(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.deleteError"),
  });
}
