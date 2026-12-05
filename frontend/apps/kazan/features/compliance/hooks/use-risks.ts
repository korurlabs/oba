"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { riskErrorKey } from "../lib/register-errors";
import { createRisk, deleteRisk, listRisks, setRiskRequirements, updateRisk } from "../api";
import { ISO27001_FRAMEWORK_KEY, type RiskListParams, type RiskRequest } from "../schemas";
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
    { vulnerabilityId, sortBy: "score", sortDirection: "desc" },
    { enabled: !!vulnerabilityId }
  );
}

/** The risks on one asset, highest score first. */
export function useRisksOfAsset(assetId: string | undefined) {
  return useRisks({ assetId, sortBy: "score", sortDirection: "desc" }, { enabled: !!assetId });
}

/*
 * An asset lists its risks, so a risk write refreshes the assets as well. A
 * failure is reported with the server's own message.
 */

function invalidateRisksAndAssets(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: RISK_KEYS.all }),
    queryClient.invalidateQueries({ queryKey: ASSET_KEYS.all }),
  ]);
}

interface SaveRiskVariables {
  /** The risk to update; absent on create. */
  riskId?: string;
  data: RiskRequest;
  /** The ISO 27001 requirement links to store, or null to leave them as they are. */
  requirementIds: string[] | null;
}

/**
 * The toast text of a failed risk write: a known refusal in the app's
 * words, else the server's message, else the fallback.
 */
function useRiskErrorMessage() {
  const t = useTranslations("compliance.risks");
  return (error: Error, fallbackKey: "toast.saveError" | "toast.deleteError") => {
    const key = riskErrorKey(error);
    return key ? t(`errors.${key}`) : error.message || t(fallbackKey);
  };
}

/**
 * Creates or updates a risk with its asset and vulnerability links, then
 * replaces its ISO 27001 requirement links when they changed, which the
 * server stores through its own endpoint.
 */
export function useSaveRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const errorMessage = useRiskErrorMessage();

  return useMutation({
    mutationFn: async ({ riskId, data, requirementIds }: SaveRiskVariables) => {
      const saved = riskId ? await updateRisk(riskId, data) : await createRisk(data);
      const savedId = saved.data?.id ?? riskId;
      if (requirementIds !== null && savedId) {
        return setRiskRequirements(savedId, {
          frameworkKey: ISO27001_FRAMEWORK_KEY,
          requirementIds,
        });
      }
      return saved;
    },
    onSuccess: (_data, { riskId }) => {
      toast.success(riskId ? t("toast.updated") : t("toast.created"));
      return invalidateRisksAndAssets(queryClient);
    },
    onError: (error: Error) => {
      toast.error(errorMessage(error, "toast.saveError"));
      // A create may have gone through before the requirement links failed.
      void invalidateRisksAndAssets(queryClient);
    },
  });
}

export function useDeleteRisk() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.risks");
  const errorMessage = useRiskErrorMessage();

  return useMutation({
    mutationFn: (riskId: string) => deleteRisk(riskId),
    onSuccess: () => {
      toast.success(t("toast.deleted"));
      return invalidateRisksAndAssets(queryClient);
    },
    onError: (error: Error) => toast.error(errorMessage(error, "toast.deleteError")),
  });
}
