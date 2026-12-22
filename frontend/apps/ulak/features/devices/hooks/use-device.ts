"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import { assignDeviceOwner, getDevice, listDeviceCommands, listDeviceProfiles } from "../api";
import { DEVICE_NOT_FOUND, OWNER_NOT_FOUND } from "../lib/device-errors";
import type { DeviceCommandQueryRequest, DeviceOwnerUpdateRequest } from "../schemas";
import { DEVICE_KEYS } from "./query-keys";

export { DEVICE_KEYS };

/** One Mac of the organization; waits for the organization. */
export function useDevice(organizationId: string | null | undefined, deviceId: string) {
  return useQuery({
    queryKey: DEVICE_KEYS.detail(organizationId ?? "", deviceId),
    queryFn: () => getDevice(organizationId!, deviceId),
    enabled: !!organizationId,
  });
}

/** One page of a Mac's command history; waits for the organization. */
export function useDeviceCommands(
  organizationId: string | null | undefined,
  deviceId: string,
  params: DeviceCommandQueryRequest
) {
  return useQuery({
    queryKey: DEVICE_KEYS.commands(organizationId ?? "", deviceId, params),
    queryFn: () => listDeviceCommands(organizationId!, deviceId, params),
    enabled: !!organizationId,
    // A new page or sort keeps the current rows until its answer arrives.
    placeholderData: (previous) => previous,
  });
}

/** Where each of the organization's profiles stands on a Mac; waits for the organization. */
export function useDeviceProfiles(organizationId: string | null | undefined, deviceId: string) {
  return useQuery({
    queryKey: DEVICE_KEYS.profiles(organizationId ?? "", deviceId),
    queryFn: () => listDeviceProfiles(organizationId!, deviceId),
    enabled: !!organizationId,
  });
}

/**
 * Sets or changes the person who uses a Mac. The device and every page of the
 * list refetch, because both show the owner. A Mac deleted meanwhile is
 * dropped from the cache instead, since a refetch would answer 404 again.
 */
export function useAssignDeviceOwner(organizationId: string, deviceId: string) {
  const t = useTranslations("devices.detail");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (data: DeviceOwnerUpdateRequest) =>
      assignDeviceOwner(organizationId, deviceId, data),
    onSuccess: () => {
      toast.success(t("ownerSuccess"));
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: DEVICE_KEYS.detail(organizationId, deviceId) }),
        queryClient.invalidateQueries({ queryKey: DEVICE_KEYS.lists(organizationId) }),
      ]);
    },
    onError: (error: Error) => {
      if (isApiError(error, OWNER_NOT_FOUND)) {
        toast.error(t("ownerNotFound"));
        return;
      }
      if (isApiError(error, DEVICE_NOT_FOUND)) {
        toast.error(t("notFound"));
        queryClient.removeQueries({ queryKey: DEVICE_KEYS.detail(organizationId, deviceId) });
        return queryClient.invalidateQueries({ queryKey: DEVICE_KEYS.lists(organizationId) });
      }
      toast.error(error.message || t("ownerError"));
    },
  });
}
