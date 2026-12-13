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
  createVulnerability,
  deleteVulnerability,
  listVulnerabilities,
  setVulnerabilityStatus,
  updateVulnerability,
} from "../api";
import { isVulnerabilityNotFound, vulnerabilityErrorKey } from "../lib/vulnerability-errors";
import type {
  VulnerabilityListParams,
  VulnerabilityRequest,
  VulnerabilityStatus,
} from "../schemas";
import { VULNERABILITY_KEYS } from "./query-keys";

export { VULNERABILITY_KEYS };

/**
 * One page of the organization's vulnerabilities. While the next page or
 * filter loads, the previous page stays on screen instead of a blank table.
 * Idle while `enabled` is false, as for a guest, whom the server refuses.
 */
export function useVulnerabilities(
  params: VulnerabilityListParams,
  options?: { enabled?: boolean }
) {
  return useQuery({
    queryKey: VULNERABILITY_KEYS.list(params),
    queryFn: () => listVulnerabilities(params),
    placeholderData: keepPreviousData,
    enabled: options?.enabled ?? true,
  });
}

/*
 * Every write can move a row to another page or out of a filter, so each one
 * refreshes every loaded page. Error toasts name a known refusal (gone, role
 * too low, invalid field) in the app's words and fall back to the server's
 * message for anything else. A vulnerability that is gone also leaves the
 * list.
 */

function invalidateVulnerabilities(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: VULNERABILITY_KEYS.all });
}

function useVulnerabilityErrorToast() {
  const queryClient = useQueryClient();
  const t = useTranslations("vulnerabilities");

  return (error: Error, fallbackKey: "toast.saveError" | "toast.deleteError") => {
    const key = vulnerabilityErrorKey(error);
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
    if (isVulnerabilityNotFound(error)) {
      void invalidateVulnerabilities(queryClient);
    }
  };
}

export function useCreateVulnerability() {
  const queryClient = useQueryClient();
  const t = useTranslations("vulnerabilities");
  const showError = useVulnerabilityErrorToast();

  return useMutation({
    mutationFn: (data: VulnerabilityRequest) => createVulnerability(data),
    onSuccess: (response) => {
      toast.success(t("toast.created", { key: response.data?.key ?? "" }));
      void invalidateVulnerabilities(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

export function useUpdateVulnerability() {
  const queryClient = useQueryClient();
  const t = useTranslations("vulnerabilities");
  const showError = useVulnerabilityErrorToast();

  return useMutation({
    mutationFn: ({
      vulnerabilityId,
      data,
    }: {
      vulnerabilityId: string;
      data: VulnerabilityRequest;
    }) => updateVulnerability(vulnerabilityId, data),
    onSuccess: () => {
      toast.success(t("toast.updated"));
      void invalidateVulnerabilities(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

/*
 * The save settles only once the list holds the new status, so the row's
 * select does not flash back to the old status while the page refetches.
 */
export function useSetVulnerabilityStatus() {
  const queryClient = useQueryClient();
  const t = useTranslations("vulnerabilities");
  const showError = useVulnerabilityErrorToast();

  return useMutation({
    mutationFn: ({
      vulnerabilityId,
      status,
    }: {
      vulnerabilityId: string;
      status: VulnerabilityStatus;
    }) => setVulnerabilityStatus(vulnerabilityId, { status }),
    onSuccess: () => {
      toast.success(t("toast.statusUpdated"));
      return invalidateVulnerabilities(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

export function useDeleteVulnerability() {
  const queryClient = useQueryClient();
  const t = useTranslations("vulnerabilities");
  const showError = useVulnerabilityErrorToast();

  return useMutation({
    mutationFn: (vulnerabilityId: string) => deleteVulnerability(vulnerabilityId),
    onSuccess: () => {
      toast.success(t("toast.deleted"));
      void invalidateVulnerabilities(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.deleteError"),
  });
}
