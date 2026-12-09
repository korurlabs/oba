"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { listFrameworks, listRequirements, setRequirementApplicability } from "../api";
import { applicabilityErrorKey } from "../lib/applicability-errors";
import { requirementByCodeParams } from "../lib/compliance-detail-params";
import type { ApplicabilityUpdateRequest, RequirementListParams } from "../schemas";
import { FRAMEWORK_KEYS, REQUIREMENT_KEYS } from "./query-keys";

export { FRAMEWORK_KEYS, REQUIREMENT_KEYS };

/** One framework by its exact key, with the organization's readiness; 0 or 1 rows. */
export function useFramework(key: string) {
  return useQuery({
    queryKey: FRAMEWORK_KEYS.byKey(key),
    queryFn: () => listFrameworks({ key }),
  });
}

/** The Statement of Applicability rows, filtered and sorted on the server. */
export function useRequirements(params: RequirementListParams, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: REQUIREMENT_KEYS.list(params),
    queryFn: () => listRequirements(params),
    enabled: options?.enabled ?? true,
  });
}

/** The ISO 27001 requirement with exactly this code, such as A.8.13: a list of at most one row. */
export function useRequirementByCode(code: string) {
  return useRequirements(requirementByCodeParams(code));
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
    mutationFn: ({
      requirementId,
      data,
    }: {
      requirementId: string;
      data: ApplicabilityUpdateRequest;
    }) => setRequirementApplicability(requirementId, data),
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
