"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import type { ApiResponse } from "@oba/shared/schema";
import {
  createRisk,
  deleteRisk,
  listRisks,
  setRiskRequirements,
  setRiskVulnerabilities,
  updateRisk,
} from "../api";
import { riskErrorKey } from "../lib/register-errors";
import {
  ISO27001_FRAMEWORK_KEY,
  RiskSortBy,
  SortDirection,
  type Risk,
  type RiskListParams,
  type RiskCreateRequest,
  type RiskUpdateRequest,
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
 * A risk is saved in steps: the risk with its assets, then its ISO 27001
 * requirement links and its vulnerability links, each through its own
 * endpoint. When the risk is saved and a link step fails, the risk exists:
 * the result carries it with the link error, the toast says that only the
 * links failed, and the dialog keeps editing that risk, so a retry updates
 * it instead of creating a second one. Each link step sends the version of
 * the risk the step before answered with, so the steps of one save never
 * refuse each other as stale.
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

/** A saved risk, and the error of its links when only those failed. */
export interface SavedRisk {
  risk: Risk;
  linkError: Error | null;
}

/** The risk of a write's response; a response without one counts as a failed save. */
function riskOf(response: ApiResponse<Risk>, message: string): Risk {
  if (!response.data) throw new Error(message);
  return response.data;
}

/** The links of a risk that have their own endpoints; null leaves a list unchanged. */
export interface RiskLinks {
  /** The ISO 27001 requirement links. */
  requirementIds: string[] | null;
  vulnerabilityIds: string[] | null;
}

/** Stores the links of a saved risk, keeping a failure apart from the save. */
export async function linkRisk(saved: Risk, links: RiskLinks): Promise<SavedRisk> {
  let risk = saved;
  try {
    if (links.requirementIds !== null) {
      const linked = await setRiskRequirements(risk.id, {
        frameworkKey: ISO27001_FRAMEWORK_KEY,
        requirementIds: links.requirementIds,
        version: risk.version,
      });
      risk = linked.data ?? risk;
    }
    if (links.vulnerabilityIds !== null) {
      const linked = await setRiskVulnerabilities(risk.id, {
        vulnerabilityIds: links.vulnerabilityIds,
        version: risk.version,
      });
      risk = linked.data ?? risk;
    }
    return { risk, linkError: null };
  } catch (error) {
    return { risk, linkError: error instanceof Error ? error : new Error(String(error)) };
  }
}

/** Reports a save: success, or saved with its links refused. */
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
      return linkRisk(risk, links);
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
  links: RiskLinks;
}

export function useUpdateRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const showError = useRiskErrorToast();
  const showSaved = useSavedRiskToast();

  return useMutation({
    mutationFn: async ({ riskId, data, links }: UpdateRiskVariables): Promise<SavedRisk> => {
      const risk = riskOf(await updateRisk(riskId, data), t("toast.saveError"));
      return linkRisk(risk, links);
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
