"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import type { ApiResponse } from "@oba/shared/schema";
import {
  createPolicy,
  deletePolicy,
  getPolicy,
  listPolicies,
  reviewPolicy,
  updatePolicy,
} from "../api";
import { showStaleToast } from "../lib/control-error-toast";
import { policyErrorKey } from "../lib/register-errors";
import {
  PolicySortBy,
  SortDirection,
  type PolicyCreateRequest,
  type PolicyDetailResponse,
  type PolicyListParams,
  type PolicyUpdateRequest,
} from "../schemas";
import { POLICY_KEYS } from "./query-keys";

export { POLICY_KEYS };

/** One stale-save toast at a time, however often the user retries the save. */
const POLICY_STALE_TOAST_ID = "compliance-policy-stale";

/** The organization's policies, without their text, filtered and sorted on the server. */
export function usePolicies(params: PolicyListParams, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: POLICY_KEYS.list(params),
    queryFn: () => listPolicies(params),
    enabled: options?.enabled ?? true,
  });
}

/** The policies that cover one control, in key order; idle while there is no control. */
export function usePoliciesOfControl(controlId: string | undefined) {
  return usePolicies(
    { controlId, sortBy: PolicySortBy.key, sortDirection: SortDirection.asc },
    { enabled: !!controlId }
  );
}

/** One policy with its text, controls and version; idle while there is no id. */
export function usePolicyDetail(
  policyId: string | null | undefined,
  options?: { enabled?: boolean }
) {
  return useQuery({
    queryKey: POLICY_KEYS.detail(policyId ?? ""),
    queryFn: () => getPolicy(policyId ?? ""),
    enabled: !!policyId && (options?.enabled ?? true),
  });
}

/*
 * Known refusals are named in the app's words; anything else falls back to
 * the server's message. A write refused as stale refetches the policies at
 * once, so an open dialog or panel shows the version someone else stored.
 * A policy found gone refreshes the list, so its row disappears.
 */

type PolicyFallbackKey = "toast.saveError" | "toast.deleteError" | "toast.reviewError";

function usePolicyErrorToast() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.policies");
  const tCompliance = useTranslations("compliance");
  return (error: Error, fallbackKey: PolicyFallbackKey) => {
    const key = policyErrorKey(error);
    if (key === "stale") {
      const reload = () => void queryClient.invalidateQueries({ queryKey: POLICY_KEYS.all });
      showStaleToast({
        id: POLICY_STALE_TOAST_ID,
        message: t("errors.stale"),
        reloadLabel: tCompliance("toast.reload"),
        reload,
      });
      reload();
      return;
    }
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
    if (key === "notFound") void queryClient.invalidateQueries({ queryKey: POLICY_KEYS.all });
  };
}

/** The policy of a write's response; a response without one counts as a failed write. */
function policyOf(
  response: ApiResponse<PolicyDetailResponse>,
  message: string
): PolicyDetailResponse {
  if (!response.data) throw new Error(message);
  return response.data;
}

export function useCreatePolicy() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.policies");
  const showError = usePolicyErrorToast();

  return useMutation({
    mutationFn: async (data: PolicyCreateRequest) =>
      policyOf(await createPolicy(data), t("toast.saveError")),
    onSuccess: (policy) => {
      toast.success(t("toast.created", { key: policy.key }));
      return queryClient.invalidateQueries({ queryKey: POLICY_KEYS.all });
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

interface UpdatePolicyVariables {
  policyId: string;
  data: PolicyUpdateRequest;
}

export function useUpdatePolicy() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.policies");
  const showError = usePolicyErrorToast();

  return useMutation({
    mutationFn: async ({ policyId, data }: UpdatePolicyVariables) =>
      policyOf(await updatePolicy(policyId, data), t("toast.saveError")),
    onSuccess: () => {
      toast.success(t("toast.updated"));
      return queryClient.invalidateQueries({ queryKey: POLICY_KEYS.all });
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

interface ReviewPolicyVariables {
  policyId: string;
  version: number;
}

/** Marks a policy reviewed today, based on the version the panel shows. */
export function useReviewPolicy() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.policies");
  const showError = usePolicyErrorToast();

  return useMutation({
    mutationFn: async ({ policyId, version }: ReviewPolicyVariables) =>
      policyOf(await reviewPolicy(policyId, { version }), t("toast.reviewError")),
    onSuccess: (policy) => {
      toast.success(t("toast.reviewed", { key: policy.key }));
      return queryClient.invalidateQueries({ queryKey: POLICY_KEYS.all });
    },
    onError: (error: Error) => showError(error, "toast.reviewError"),
  });
}

export function useDeletePolicy() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.policies");
  const showError = usePolicyErrorToast();

  return useMutation({
    mutationFn: (policyId: string) => deletePolicy(policyId),
    onSuccess: (_, policyId) => {
      toast.success(t("toast.deleted"));
      queryClient.removeQueries({ queryKey: POLICY_KEYS.detail(policyId) });
      return queryClient.invalidateQueries({ queryKey: POLICY_KEYS.all });
    },
    onError: (error: Error) => showError(error, "toast.deleteError"),
  });
}
