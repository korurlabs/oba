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
  getControl,
  listControls,
  setControlOutcome,
  setControlStatus,
  updateControl,
} from "../api";
import { isControlNotFound, isControlStale } from "../lib/control-errors";
import { showControlErrorToast, type ControlErrorFallbackKey } from "../lib/control-error-toast";
import type {
  ControlCreateRequest,
  ControlDetailResponse,
  ControlListResponse,
  ControlOutcome,
  ControlStatus,
  ControlUpdateRequest,
} from "../schemas";
import type { ApiResponse } from "@oba/shared/schema";
import { CONTROL_KEYS, COMPLIANCE_SCORE_KEYS, RISK_KEYS } from "./query-keys";

export { CONTROL_KEYS };

/**
 * The organization's controls, sorted by category, then number; `status`
 * filters them. Idle while `enabled` is false, as for a reader the server
 * refuses compliance.
 */
export function useControls(status?: ControlStatus, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: CONTROL_KEYS.list(status),
    queryFn: () => listControls(status ? { status } : undefined),
    enabled: options?.enabled ?? true,
  });
}

/**
 * The control with exactly this key, case ignored: a list of at most one
 * row. A control page finds its control by the key in its URL.
 */
export function useControlByKey(key: string) {
  return useQuery({
    queryKey: CONTROL_KEYS.byKey(key),
    queryFn: () => listControls({ key }),
  });
}

/** One control with its version and requirement links; idle until `controlId` is set and `enabled`. */
export function useControl(controlId: string | undefined, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: CONTROL_KEYS.detail(controlId ?? ""),
    queryFn: () => getControl(controlId as string),
    enabled: !!controlId && (options?.enabled ?? true),
  });
}

/*
 * The server recalculates the score in the same transaction as a create,
 * delete, outcome, weight or category change, so those writes refresh the
 * score and trend with the list. A status change never affects the score and
 * refreshes only the list.
 *
 * The list rows carry neither the version nor the requirement links, so
 * every write but create is based on the control's detail. An update,
 * outcome or status save answers with the saved detail, which replaces the
 * cached detail and patches the cached list rows at once, so a second quick
 * save on the same control sends the new version instead of being refused as
 * stale while the refetch is still on its way. Every successful write still
 * refetches the lists, for what the answer does not show (other controls,
 * the score).
 *
 * Error toasts name a known refusal (duplicate name, control gone, not an
 * admin, invalid field, changed by someone else) in the app's words and fall
 * back to the server's message for anything else. A control that is gone
 * also leaves the list; a stale save offers a Reload action, which by
 * default refetches the controls, the cached detail included.
 */

function invalidateControls(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: CONTROL_KEYS.all });
}

/*
 * After a successful write the cached detail is the server's answer and
 * stays as it is; only the lists, the score and the risks are read again.
 * A risk shows the key, name and outcome of the controls that treat it, so
 * a changed or deleted control must not linger on the risk register.
 */
function invalidateControlListsAndScore(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: CONTROL_KEYS.lists() }),
    queryClient.invalidateQueries({ queryKey: COMPLIANCE_SCORE_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
  ]);
}

function invalidateControlsAndScore(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: CONTROL_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: COMPLIANCE_SCORE_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
  ]);
}

/** The list row of a control detail: the detail without its version and requirement links. */
export function toControlListRow(detail: ControlDetailResponse): ControlListResponse {
  return {
    id: detail.id,
    key: detail.key,
    number: detail.number,
    name: detail.name,
    description: detail.description,
    expected: detail.expected,
    weight: detail.weight,
    category: detail.category,
    outcome: detail.outcome,
    status: detail.status,
    updatedAt: detail.updatedAt,
  };
}

/**
 * Puts a saved control into the cache: its detail replaces the cached
 * detail, and its row replaces the old one in every cached list, keeping the
 * list order. A list filtered by another status drops it, since the control
 * no longer belongs there; the list of its new status gets it from the
 * refetch.
 */
export function writeSavedControl(
  queryClient: QueryClient,
  saved: ControlDetailResponse | undefined
) {
  if (!saved) return;
  queryClient.setQueryData<ApiResponse<ControlDetailResponse>>(CONTROL_KEYS.detail(saved.id), {
    success: true,
    message: "",
    data: saved,
  });
  const row = toControlListRow(saved);
  const belongsTo = new Set([
    hashKey(CONTROL_KEYS.list()),
    hashKey(CONTROL_KEYS.list(saved.status)),
  ]);
  const lists = queryClient.getQueriesData<ApiResponse<ControlListResponse[]>>({
    queryKey: CONTROL_KEYS.lists(),
  });
  for (const [queryKey, response] of lists) {
    if (!Array.isArray(response?.data)) continue;
    const belongs = belongsTo.has(hashKey(queryKey));
    const next = belongs
      ? response.data.map((control) => (control.id === saved.id ? row : control))
      : response.data.filter((control) => control.id !== saved.id);
    queryClient.setQueryData<ApiResponse<ControlListResponse[]>>(queryKey, {
      ...response,
      data: next,
    });
  }
}

function detailOf(response: ApiResponse<ControlDetailResponse>): ControlDetailResponse {
  if (!response.data) throw new Error(response.message);
  return response.data;
}

/**
 * The control's detail a write is based on: the cached one while it is
 * still valid (the answer of this client's last write or read), otherwise a
 * fresh read. A reload or a refused write invalidates the cached detail, so
 * the next write reads it again. Throws when the control cannot be read,
 * 404 `KAZ_NOT_020` included.
 */
export async function loadControlDetail(
  queryClient: QueryClient,
  controlId: string
): Promise<ControlDetailResponse> {
  const response = await queryClient.fetchQuery({
    queryKey: CONTROL_KEYS.detail(controlId),
    queryFn: () => getControl(controlId),
    staleTime: Infinity,
  });
  return detailOf(response);
}

/**
 * Reads the control's detail again and refetches the lists, returning the
 * latest copy. Throws when the control cannot be read, so the caller can say
 * so instead of showing the old copy as the latest; a control that is gone
 * throws 404 `KAZ_NOT_020`.
 */
export async function reloadControl(
  queryClient: QueryClient,
  controlId: string
): Promise<ControlDetailResponse> {
  const response = await queryClient.fetchQuery({
    queryKey: CONTROL_KEYS.detail(controlId),
    queryFn: () => getControl(controlId),
    staleTime: 0,
  });
  await queryClient.invalidateQueries({ queryKey: CONTROL_KEYS.lists() });
  return detailOf(response);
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

  // The control id is known for every write but create.
  return (error: Error, fallbackKey: ControlErrorFallbackKey, controlId?: string) => {
    showControlErrorToast(error, {
      t,
      fallbackKey,
      reload: onReload ?? (() => void invalidateControls(queryClient)),
    });
    if (controlId && isControlStale(error)) {
      // The cached detail is behind the server, so the next write reads it
      // again instead of repeating the refused version. Nothing is refetched
      // until the user asks for it.
      void queryClient.invalidateQueries({
        queryKey: CONTROL_KEYS.detail(controlId),
        refetchType: "none",
      });
    }
    if (isControlNotFound(error)) {
      if (controlId) queryClient.removeQueries({ queryKey: CONTROL_KEYS.detail(controlId) });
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
      void invalidateControlListsAndScore(queryClient);
    },
    onError: (error: Error, { controlId }) => showError(error, "toast.saveError", controlId),
  });
}

/**
 * Sets the outcome and the status it implies; the score follows at once. The
 * version comes from the control's detail, read first when none is cached.
 */
export function useSetControlOutcome() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast();

  return useMutation({
    mutationFn: async ({ controlId, outcome }: { controlId: string; outcome: ControlOutcome }) => {
      const { version } = await loadControlDetail(queryClient, controlId);
      return setControlOutcome(controlId, { outcome, version });
    },
    onSuccess: (response) => {
      writeSavedControl(queryClient, response.data);
      toast.success(t("toast.outcomeUpdated"));
      void invalidateControlListsAndScore(queryClient);
    },
    onError: (error: Error, { controlId }) => showError(error, "toast.saveError", controlId),
  });
}

/*
 * The version comes from the control's detail, read first when none is
 * cached. The saved control goes into the cache before the save settles, and
 * the save settles only once the refetch lands, so a card moved on the board
 * stays in its new column instead of flashing back.
 */
export function useSetControlStatus() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast();

  return useMutation({
    mutationFn: async ({ controlId, status }: { controlId: string; status: ControlStatus }) => {
      const { version } = await loadControlDetail(queryClient, controlId);
      return setControlStatus(controlId, { status, version });
    },
    onSuccess: (response) => {
      writeSavedControl(queryClient, response.data);
      toast.success(t("toast.statusUpdated"));
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: CONTROL_KEYS.lists() }),
        queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
      ]);
    },
    onError: (error: Error, { controlId }) => showError(error, "toast.saveError", controlId),
  });
}

export function useDeleteControl() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance");
  const showError = useControlErrorToast();

  return useMutation({
    mutationFn: (controlId: string) => deleteControl(controlId),
    onSuccess: (_, controlId) => {
      toast.success(t("toast.deleted"));
      queryClient.removeQueries({ queryKey: CONTROL_KEYS.detail(controlId) });
      // The page lookups are keyed by the control's key, which the id does not
      // give; dropping them all keeps a revisit from showing the deleted control.
      queryClient.removeQueries({ queryKey: CONTROL_KEYS.byKeys() });
      void invalidateControlListsAndScore(queryClient);
    },
    onError: (error: Error, controlId) => showError(error, "toast.deleteError", controlId),
  });
}
