"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import {
  getComplianceSettings,
  getKazanSettings,
  updateComplianceSettings,
  updateKazanSettings,
} from "../api";
import type { ComplianceSettingsUpdateRequest, KazanSettingsUpdateRequest } from "../schemas";
import { APP_SETTING_KEYS } from "./query-keys";

/**
 * Query keys live in the boundary-safe `./query-keys` module (no "use client").
 * Re-exported here for client consumers.
 */
export { APP_SETTING_KEYS };

/**
 * Kazan's settings of the organization. `canOpenKazan` is the viewer's own
 * Kazan access from the current user: the Kazan API refuses anyone without
 * it, so no request is sent for them.
 */
export function useKazanSettings(organizationId: string | null | undefined, canOpenKazan: boolean) {
  return useQuery({
    queryKey: APP_SETTING_KEYS.kazan(organizationId ?? ""),
    queryFn: () => getKazanSettings(organizationId!),
    enabled: !!organizationId && canOpenKazan,
  });
}

export function useUpdateKazanSettings(organizationId: string) {
  const t = useTranslations("appSettings.kazan");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (data: KazanSettingsUpdateRequest) => updateKazanSettings(organizationId, data),
    onSuccess: (response) => {
      toast.success(t("updateSuccess"));
      // The answer holds the prefix in force, so the form and the overview show it at once.
      queryClient.setQueryData(APP_SETTING_KEYS.kazan(organizationId), response);
      return queryClient.invalidateQueries({
        queryKey: APP_SETTING_KEYS.kazan(organizationId),
      });
    },
    onError: (error: Error) => {
      toast.error(error.message || t("updateError"));
    },
  });
}

/**
 * Kazan's compliance settings of the organization: the control key prefix.
 * Like `useKazanSettings`, no request is sent for a viewer who cannot open Kazan.
 */
export function useComplianceSettings(
  organizationId: string | null | undefined,
  canOpenKazan: boolean
) {
  return useQuery({
    queryKey: APP_SETTING_KEYS.kazanCompliance(organizationId ?? ""),
    queryFn: () => getComplianceSettings(organizationId!),
    enabled: !!organizationId && canOpenKazan,
  });
}

export function useUpdateComplianceSettings(organizationId: string) {
  const t = useTranslations("appSettings.kazan");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (data: ComplianceSettingsUpdateRequest) =>
      updateComplianceSettings(organizationId, data),
    onSuccess: (response) => {
      toast.success(t("updateSuccess"));
      // The answer holds the prefix in force, so the form and the overview show it at once.
      queryClient.setQueryData(APP_SETTING_KEYS.kazanCompliance(organizationId), response);
      return queryClient.invalidateQueries({
        queryKey: APP_SETTING_KEYS.kazanCompliance(organizationId),
      });
    },
    onError: (error: Error) => {
      toast.error(error.message || t("updateError"));
    },
  });
}
