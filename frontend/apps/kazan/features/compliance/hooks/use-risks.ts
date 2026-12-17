"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import type { ApiResponse } from "@oba/shared/schema";
import {
  approveRisk,
  createRisk,
  deleteRisk,
  getRisk,
  listRisks,
  reviewRisk,
  updateRisk,
} from "../api";
import { showStaleToast } from "../lib/control-error-toast";
import { riskByKeyParams } from "../lib/compliance-detail-params";
import { riskErrorKey } from "../lib/register-errors";
import {
  RiskSortBy,
  SortDirection,
  type RiskApprovalCreateRequest,
  type RiskCreateRequest,
  type RiskDetailResponse,
  type RiskListParams,
  type RiskReviewCreateRequest,
  type RiskUpdateRequest,
} from "../schemas";
import { ASSET_KEYS, RISK_KEYS } from "./query-keys";

export { RISK_KEYS };

/** One stale-save toast at a time, however often the user retries the save. */
const RISK_STALE_TOAST_ID = "compliance-risk-stale";

/** The organization's risks, filtered and sorted on the server. */
export function useRisks(params: RiskListParams, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: RISK_KEYS.list(params),
    queryFn: () => listRisks(params),
    enabled: options?.enabled ?? true,
  });
}

/** One risk with its link ids and version, as an edit is based on; idle while there is no id. */
export function useRiskDetail(riskId: string | null | undefined, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: RISK_KEYS.detail(riskId ?? ""),
    queryFn: () => getRisk(riskId ?? ""),
    enabled: !!riskId && (options?.enabled ?? true),
  });
}

/** The risks a vulnerability makes more likely, highest score first. */
export function useRisksOfVulnerability(vulnerabilityId: string | undefined) {
  return useRisks(
    { vulnerabilityId, sortBy: RiskSortBy.score, sortDirection: SortDirection.desc },
    { enabled: !!vulnerabilityId }
  );
}

/** The risk with exactly this key, case ignored: a list of at most one row. */
export function useRiskByKey(key: string) {
  return useRisks(riskByKeyParams(key));
}

/** The risks one control treats, highest score first. */
export function useRisksOfControl(controlId: string | undefined) {
  return useRisks(
    { controlId, sortBy: RiskSortBy.score, sortDirection: SortDirection.desc },
    { enabled: !!controlId }
  );
}

/** The risks with a control that meets one requirement, highest score first. */
export function useRisksOfRequirement(requirementId: string | undefined) {
  return useRisks(
    { requirementId, sortBy: RiskSortBy.score, sortDirection: SortDirection.desc },
    { enabled: !!requirementId }
  );
}

/** The risks on one asset, highest score first. */
export function useRisksOfAsset(assetId: string | undefined) {
  return useRisks(
    { assetId, sortBy: RiskSortBy.score, sortDirection: SortDirection.desc },
    { enabled: !!assetId }
  );
}

/*
 * An asset lists its risks, so a risk write refreshes the assets as well.
 * Known refusals are named in the app's words; anything else falls back to
 * the server's message. A save refused as stale refetches the risk at once,
 * so the open dialog refills with the version someone else stored.
 *
 * An edit stores the risk and all its links in one write. A new risk is
 * created with its assets only, since the create takes no other links; its
 * control and vulnerability links then go in an update based on the
 * version the create answered with. When that update fails, the risk exists:
 * the result carries it with the link error, the toast says that only the
 * links failed, and the dialog keeps editing that risk, so a retry updates
 * it instead of creating a second one.
 */

function invalidateRisksAndAssets(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: ASSET_KEYS.all }),
  ]);
}

function useRiskErrorToast() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const tCompliance = useTranslations("compliance");
  return (
    error: Error,
    fallbackKey: "toast.saveError" | "toast.deleteError" | "review.toast.error"
  ) => {
    const key = riskErrorKey(error);
    if (key === "stale") {
      const reload = () => void queryClient.invalidateQueries({ queryKey: RISK_KEYS.all });
      showStaleToast({
        id: RISK_STALE_TOAST_ID,
        message: t("errors.stale"),
        reloadLabel: tCompliance("toast.reload"),
        reload,
      });
      reload();
      return;
    }
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
    if (key === "notFound") void invalidateRisksAndAssets(queryClient);
  };
}

/** A saved risk, and the error of its links when only those failed. */
export interface SavedRisk {
  risk: RiskDetailResponse;
  linkError: Error | null;
}

/** The risk of a write's response; a response without one counts as a failed save. */
function riskOf(response: ApiResponse<RiskDetailResponse>, message: string): RiskDetailResponse {
  if (!response.data) throw new Error(message);
  return response.data;
}

/** The links a create cannot carry, each the full set the new risk should hold. */
export interface RiskLinks {
  controlIds: string[];
  vulnerabilityIds: string[];
}

/**
 * Stores the control and vulnerability links of a risk just created from
 * `data`, keeping a failure apart from the create. Without links there is
 * nothing to write. The update is based on the version the create answered
 * with, so it is never refused as stale by the create just before it.
 */
export async function linkRisk(
  created: RiskDetailResponse,
  data: RiskCreateRequest,
  links: RiskLinks
): Promise<SavedRisk> {
  if (links.controlIds.length === 0 && links.vulnerabilityIds.length === 0) {
    return { risk: created, linkError: null };
  }
  try {
    const linked = await updateRisk(created.id, {
      ...data,
      controlIds: links.controlIds,
      vulnerabilityIds: links.vulnerabilityIds,
      version: created.version,
    });
    return { risk: linked.data ?? created, linkError: null };
  } catch (error) {
    return { risk: created, linkError: error instanceof Error ? error : new Error(String(error)) };
  }
}

/** Reports a save: success, or created with its links refused. */
function useSavedRiskToast() {
  const t = useTranslations("compliance.risks");
  const tErrors = useTranslations("compliance.risks.errors");
  return ({ risk, linkError }: SavedRisk, successKey: "toast.created" | "toast.updated") => {
    if (!linkError) {
      toast.success(t(successKey));
      return;
    }
    const code = riskErrorKey(linkError);
    toast.warning(t("toast.linksFailed", { key: risk.key }), {
      description: code ? tErrors(code) : linkError.message,
    });
  };
}

interface CreateRiskVariables {
  data: RiskCreateRequest;
  links: RiskLinks;
}

export function useCreateRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const showError = useRiskErrorToast();
  const showSaved = useSavedRiskToast();

  return useMutation({
    mutationFn: async ({ data, links }: CreateRiskVariables): Promise<SavedRisk> => {
      const risk = riskOf(await createRisk(data), t("toast.saveError"));
      return linkRisk(risk, data, links);
    },
    onSuccess: (saved) => {
      showSaved(saved, "toast.created");
      return invalidateRisksAndAssets(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

interface UpdateRiskVariables {
  riskId: string;
  data: RiskUpdateRequest;
}

export function useUpdateRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const showError = useRiskErrorToast();
  const showSaved = useSavedRiskToast();

  return useMutation({
    mutationFn: async ({ riskId, data }: UpdateRiskVariables): Promise<SavedRisk> => {
      const risk = riskOf(await updateRisk(riskId, data), t("toast.saveError"));
      return { risk, linkError: null };
    },
    onSuccess: (saved) => {
      showSaved(saved, "toast.updated");
      return invalidateRisksAndAssets(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

export function useDeleteRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const showError = useRiskErrorToast();

  return useMutation({
    mutationFn: (riskId: string) => deleteRisk(riskId),
    onSuccess: (_, riskId) => {
      toast.success(t("toast.deleted"));
      queryClient.removeQueries({ queryKey: RISK_KEYS.detail(riskId) });
      return invalidateRisksAndAssets(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.deleteError"),
  });
}

interface ReviewRiskVariables {
  riskId: string;
  data: RiskReviewCreateRequest;
}

/*
 * A review moves the risk's review dates, which only the risk pages show, so it refreshes the risks alone. A refusal is reported as for
 * any risk write: a stale version reloads the risk, so the open dialog sends
 * the new version on the next try with the entered values kept.
 */
export function useReviewRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const showError = useRiskErrorToast();

  return useMutation({
    mutationFn: async ({ riskId, data }: ReviewRiskVariables): Promise<RiskDetailResponse> =>
      riskOf(await reviewRisk(riskId, data), t("review.toast.error")),
    onSuccess: () => {
      toast.success(t("review.toast.recorded"));
      return queryClient.invalidateQueries({ queryKey: RISK_KEYS.all });
    },
    onError: (error: Error) => showError(error, "review.toast.error"),
  });
}

interface ApproveRiskVariables {
  riskId: string;
  data: RiskApprovalCreateRequest;
}

/*
 * The owner's approval moves the risk's approval, review dates and history,
 * which the risk pages show, so it refreshes the risks: the list, the detail
 * and the reviews it carries. A risk changed since the owner read it is not
 * reloaded on its own: the owner approves the assessment as read, so the
 * toast asks them to reload and look at the change before approving again.
 */
export function useApproveRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const tCompliance = useTranslations("compliance");

  return useMutation({
    mutationFn: async ({ riskId, data }: ApproveRiskVariables): Promise<RiskDetailResponse> =>
      riskOf(await approveRisk(riskId, data), t("approve.toast.error")),
    onSuccess: () => {
      toast.success(t("approve.toast.approved"));
      return queryClient.invalidateQueries({ queryKey: RISK_KEYS.all });
    },
    onError: (error: Error) => {
      const key = riskErrorKey(error);
      if (key === "stale") {
        showStaleToast({
          id: RISK_STALE_TOAST_ID,
          message: t("approve.errors.stale"),
          reloadLabel: tCompliance("toast.reload"),
          reload: () => void queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
        });
        return;
      }
      toast.error(key ? t(`errors.${key}`) : error.message || t("approve.toast.error"));
      if (key === "notFound") void invalidateRisksAndAssets(queryClient);
    },
  });
}
