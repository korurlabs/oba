"use client";

import { useMutation, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import { revealFileVaultKey, runDeviceAction, syncDevice, type DeviceAction } from "../api";
import { DEVICE_ACTION_ERROR_KEYS, DEVICE_NOT_FOUND } from "../lib/device-errors";
import type { DeviceActionRequest, DeviceLockRequest, DeviceSecretRevealRequest } from "../schemas";
import { DEVICE_KEYS } from "./query-keys";

/**
 * Shows why an action was refused. A Mac deleted meanwhile is dropped from the
 * cache, since a refetch would answer 404 again.
 */
function useActionErrorHandler(organizationId: string, deviceId: string) {
  const t = useTranslations("devices");
  const queryClient = useQueryClient();

  return (error: Error) => {
    if (isApiError(error, DEVICE_NOT_FOUND)) {
      toast.error(t("detail.notFound"));
      queryClient.removeQueries({ queryKey: DEVICE_KEYS.detail(organizationId, deviceId) });
      return queryClient.invalidateQueries({ queryKey: DEVICE_KEYS.lists(organizationId) });
    }
    const key = isApiError(error) && error.code ? DEVICE_ACTION_ERROR_KEYS[error.code] : undefined;
    toast.error(key ? t(`actions.${key}`) : error.message || t("actions.error"));
  };
}

/** The device, its command history and the list rows show what an action changed. */
function invalidateDevice(queryClient: QueryClient, organizationId: string, deviceId: string) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: DEVICE_KEYS.detail(organizationId, deviceId) }),
    queryClient.invalidateQueries({
      queryKey: DEVICE_KEYS.deviceCommands(organizationId, deviceId),
    }),
    queryClient.invalidateQueries({ queryKey: DEVICE_KEYS.lists(organizationId) }),
  ]);
}

/** Queues a lock, an erase or a retirement of the Mac. */
export function useDeviceAction(organizationId: string, deviceId: string, action: DeviceAction) {
  const t = useTranslations("devices.actions");
  const queryClient = useQueryClient();
  const onError = useActionErrorHandler(organizationId, deviceId);

  return useMutation({
    mutationFn: (data: DeviceActionRequest | DeviceLockRequest) =>
      runDeviceAction(organizationId, deviceId, action, data),
    onSuccess: () => {
      toast.success(t(`${action}.success`));
      return invalidateDevice(queryClient, organizationId, deviceId);
    },
    onError,
  });
}

/**
 * Asks the Mac for fresh inventory. A Mac that still has every inventory
 * command waiting gets nothing new, and the toast says so. The history
 * refetches to show the queued commands.
 */
export function useSyncDevice(organizationId: string, deviceId: string) {
  const t = useTranslations("devices.actions.sync");
  const queryClient = useQueryClient();
  const onError = useActionErrorHandler(organizationId, deviceId);

  return useMutation({
    mutationFn: () => syncDevice(organizationId, deviceId),
    onSuccess: (response: Awaited<ReturnType<typeof syncDevice>>) => {
      toast.success(response.data?.length ? t("success") : t("alreadyWaiting"));
      return queryClient.invalidateQueries({
        queryKey: DEVICE_KEYS.deviceCommands(organizationId, deviceId),
      });
    },
    onError,
  });
}

/**
 * Reveals the Mac's FileVault recovery key. The key lives only in this
 * mutation's state: `gcTime: 0` drops it as soon as the dialog that holds it
 * unmounts, and the dialog resets it when it closes. A reveal asks a managed
 * Mac to replace the key it exposed, so the command history refetches to show
 * that rotation; the refetch is not awaited, so the key shows as soon as the
 * API answers.
 */
export function useRevealFileVaultKey(organizationId: string, deviceId: string) {
  const queryClient = useQueryClient();
  const onError = useActionErrorHandler(organizationId, deviceId);

  return useMutation({
    mutationFn: (data: DeviceSecretRevealRequest) =>
      revealFileVaultKey(organizationId, deviceId, data),
    gcTime: 0,
    onSuccess: () => {
      void queryClient.invalidateQueries({
        queryKey: DEVICE_KEYS.deviceCommands(organizationId, deviceId),
      });
    },
    onError,
  });
}
