"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import { getDeviceBaseline, updateDeviceBaseline } from "../api";
import { BASELINE_VERSION_OUTDATED } from "../lib/device-errors";
import type { DeviceBaselineUpdateRequest } from "../schemas";
import { DEVICE_KEYS } from "./query-keys";

/** The organization's effective baseline; waits for the organization. */
export function useDeviceBaseline(organizationId: string | null | undefined) {
  return useQuery({
    queryKey: DEVICE_KEYS.baseline(organizationId ?? ""),
    queryFn: () => getDeviceBaseline(organizationId!),
    enabled: !!organizationId,
  });
}

/**
 * Replaces the baseline. The baseline refetches after a save, and also after a
 * save refused because another owner changed it meanwhile: the form then shows
 * that owner's settings with the current version, so the next save is based on
 * what is stored.
 */
export function useUpdateDeviceBaseline(organizationId: string) {
  const t = useTranslations("devices.policy");
  const queryClient = useQueryClient();
  const refetchBaseline = () =>
    queryClient.invalidateQueries({ queryKey: DEVICE_KEYS.baseline(organizationId) });

  return useMutation({
    mutationFn: (data: DeviceBaselineUpdateRequest) => updateDeviceBaseline(organizationId, data),
    onSuccess: () => {
      toast.success(t("saveSuccess"));
      // Returned so the mutation stays pending until the baseline has refetched.
      return refetchBaseline();
    },
    onError: (error: Error) => {
      if (isApiError(error, BASELINE_VERSION_OUTDATED)) {
        toast.error(t("versionOutdated"));
        return refetchBaseline();
      }
      toast.error(error.message || t("saveError"));
    },
  });
}
