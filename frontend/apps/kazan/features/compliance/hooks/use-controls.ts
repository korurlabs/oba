"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import {
  createControl,
  deleteControl,
  listControls,
  setControlOutcome,
  setControlStatus,
  updateControl,
} from "../api";
import { controlErrorKey, isControlNotFound } from "../lib/control-errors";
import type { ControlOutcome, ControlRequest, ControlStatus } from "../schemas";
import { CONTROL_KEYS, COMPLIANCE_SCORE_KEYS } from "./query-keys";

export { CONTROL_KEYS };

/** The organization's controls, sorted by category, sort order and name; `status` filters them. */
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
 * Error toasts name a known refusal (duplicate name, control gone, not an
 * admin, invalid field) in the app's words and fall back to the server's
 * message for anything else. A control that is gone also leaves the list.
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

function useControlErrorToast() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");

  return (error: Error, fallbackKey: "toast.saveError" | "toast.deleteError") => {
    const key = controlErrorKey(error);
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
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
    mutationFn: (data: ControlRequest) => createControl(data),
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
export function useUpdateControl() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast();

  return useMutation({
    mutationFn: ({ controlId, data }: { controlId: string; data: ControlRequest }) =>
      updateControl(controlId, data),
    onSuccess: () => {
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
    mutationFn: ({ controlId, outcome }: { controlId: string; outcome: ControlOutcome }) =>
      setControlOutcome(controlId, { outcome }),
    onSuccess: () => {
      toast.success(t("toast.outcomeUpdated"));
      void invalidateControlsAndScore(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

/*
 * The save settles only once the list holds the new status, so a card moved
 * on the board stays in its new column instead of flashing back while the
 * list refetches.
 */
export function useSetControlStatus() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast();

  return useMutation({
    mutationFn: ({ controlId, status }: { controlId: string; status: ControlStatus }) =>
      setControlStatus(controlId, { status }),
    onSuccess: () => {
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
