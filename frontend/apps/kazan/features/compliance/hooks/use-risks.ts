"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import type { ApiResponse } from "@oba/shared/schema";
import { createRisk, deleteRisk, listRisks, setRiskRequirements, updateRisk } from "../api";
import { riskErrorKey } from "../lib/register-errors";
import {
  ISO27001_FRAMEWORK_KEY,
  RiskSortBy,
  SortDirection,
  type Risk,
  type RiskListParams,
  type RiskRequest,
} from "../schemas";
import { ASSET_KEYS, RISK_KEYS } from "./query-keys";

export { RISK_KEYS };

/** The organization's risks, filtered and sorted on the server. */
export function useRisks(params: RiskListParams, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: RISK_KEYS.list(params),
    queryFn: () => listRisks(params),
    enabled: options?.enabled ?? true,
  });
}

/** The risks a vulnerability makes more likely, highest score first. */
export function useRisksOfVulnerability(vulnerabilityId: string | undefined) {
  return useRisks(
    { vulnerabilityId, sortBy: RiskSortBy.score, sortDirection: SortDirection.desc },
    { enabled: !!vulnerabilityId }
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
 * the server's message.
 *
 * A risk is saved in two steps: the risk with its asset and vulnerability
 * links, then its ISO 27001 requirement links through their own endpoint.
 * When the first step succeeds and the second fails, the risk exists: the
 * result carries it with the link error, the toast says that only the links
 * failed, and the dialog keeps editing that risk, so a retry updates it
 * instead of creating a second one.
 */

function invalidateRisksAndAssets(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: ASSET_KEYS.all }),
  ]);
}

function useRiskErrorToast() {
  const t = useTranslations("compliance.risks");
  return (error: Error, fallbackKey: "toast.saveError" | "toast.deleteError") => {
    const key = riskErrorKey(error);
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
  };
}

/** A saved risk, and the error of its requirement links when only those failed. */
export interface SavedRisk {
  risk: Risk;
  linkError: Error | null;
}

/** The risk of a write's response; a response without one counts as a failed save. */
function riskOf(response: ApiResponse<Risk>, message: string): Risk {
  if (!response.data) throw new Error(message);
  return response.data;
}

/** Stores the requirement links of a saved risk, keeping a failure apart from the save. */
async function linkRequirements(risk: Risk, requirementIds: string[] | null): Promise<SavedRisk> {
  if (requirementIds === null) return { risk, linkError: null };
  try {
    const linked = await setRiskRequirements(risk.id, {
      frameworkKey: ISO27001_FRAMEWORK_KEY,
      requirementIds,
    });
    return { risk: linked.data ?? risk, linkError: null };
  } catch (error) {
    return { risk, linkError: error instanceof Error ? error : new Error(String(error)) };
  }
}

/** Reports a save: success, or saved with the requirement links refused. */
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
  data: RiskRequest;
  /** The ISO 27001 requirement links to store, or null to store none. */
  requirementIds: string[] | null;
}

export function useCreateRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const showError = useRiskErrorToast();
  const showSaved = useSavedRiskToast();

  return useMutation({
    mutationFn: async ({ data, requirementIds }: CreateRiskVariables): Promise<SavedRisk> => {
      const risk = riskOf(await createRisk(data), t("toast.saveError"));
      return linkRequirements(risk, requirementIds);
    },
    onSuccess: (saved) => {
      showSaved(saved, "toast.created");
      return invalidateRisksAndAssets(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

interface UpdateRiskVariables extends CreateRiskVariables {
  riskId: string;
}

export function useUpdateRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const showError = useRiskErrorToast();
  const showSaved = useSavedRiskToast();

  return useMutation({
    mutationFn: async ({
      riskId,
      data,
      requirementIds,
    }: UpdateRiskVariables): Promise<SavedRisk> => {
      const risk = riskOf(await updateRisk(riskId, data), t("toast.saveError"));
      return linkRequirements(risk, requirementIds);
    },
    onSuccess: (saved) => {
      showSaved(saved, "toast.updated");
      return invalidateRisksAndAssets(queryClient);
    },
    onError: (error: Error) => {
      showError(error, "toast.saveError");
      if (riskErrorKey(error) === "notFound") void invalidateRisksAndAssets(queryClient);
    },
  });
}

export function useDeleteRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const showError = useRiskErrorToast();

  return useMutation({
    mutationFn: (riskId: string) => deleteRisk(riskId),
    onSuccess: () => {
      toast.success(t("toast.deleted"));
      return invalidateRisksAndAssets(queryClient);
    },
    onError: (error: Error) => {
      showError(error, "toast.deleteError");
      if (riskErrorKey(error) === "notFound") void invalidateRisksAndAssets(queryClient);
    },
  });
}
