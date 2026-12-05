"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useQueryStates } from "nuqs";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { listFrameworks, listRequirements, setRequirementApplicability } from "../api";
import { applicabilityErrorKey } from "../lib/readiness";
import type { ApplicabilityRequest, RequirementListParams } from "../schemas";
import { FRAMEWORK_KEYS, REQUIREMENT_KEYS } from "./query-keys";
import { soaFilterParams } from "./soa-filter-params";

export { FRAMEWORK_KEYS, REQUIREMENT_KEYS };

/** The search, applicable filter and sort of the Statement of Applicability, from the URL. */
export function useSoaFilterParams() {
  return useQueryStates(soaFilterParams);
}

/** One framework by its exact key, with the organization's readiness; 0 or 1 rows. */
export function useFramework(key: string) {
  return useQuery({
    queryKey: FRAMEWORK_KEYS.byKey(key),
    queryFn: () => listFrameworks({ key }),
  });
}

/** The Statement of Applicability rows, filtered and sorted on the server. */
export function useRequirements(params: RequirementListParams) {
  return useQuery({
    queryKey: REQUIREMENT_KEYS.list(params),
    queryFn: () => listRequirements(params),
  });
}

/*
 * Applicability moves the requirement's status and the framework's
 * readiness, so a save refreshes both. Known refusals are named in the app's
 * words; anything else falls back to the server's message. A requirement
 * that is gone refreshes the list as well.
 */
export function useSetRequirementApplicability() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.soa");

  const refresh = () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: REQUIREMENT_KEYS.all }),
      queryClient.invalidateQueries({ queryKey: FRAMEWORK_KEYS.all }),
    ]);

  return useMutation({
    mutationFn: ({ requirementId, data }: { requirementId: string; data: ApplicabilityRequest }) =>
      setRequirementApplicability(requirementId, data),
    onSuccess: () => {
      toast.success(t("toast.saved"));
      return refresh();
    },
    onError: (error: Error) => {
      const key = applicabilityErrorKey(error);
      toast.error(key ? t(`errors.${key}`) : error.message || t("toast.saveError"));
      if (key === "notFound") void refresh();
    },
  });
}
