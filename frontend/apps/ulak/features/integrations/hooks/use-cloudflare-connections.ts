"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import {
  createCloudflareConnection,
  deleteCloudflareConnection,
  listCloudflareConnections,
  updateCloudflareConnection,
} from "../api";
import type { CloudflareConnectionRequest, CloudflareConnectionUpdate } from "../schemas";
import { CLOUDFLARE_CONNECTION_KEYS } from "./query-keys";

/** The refusals with their own sentence under `integrations.cloudflare.errors`. */
const KNOWN_ERRORS = ["CFL_NOT_001", "CFL_STA_001", "CFL_STA_002", "CFL_STA_003"] as const;

function knownErrorOf(error: unknown) {
  return isApiError(error) ? (KNOWN_ERRORS.find((code) => code === error.code) ?? null) : null;
}

/** Whether another admin connected, changed or deleted the connection first. */
export function isStaleCloudflareError(error: unknown): boolean {
  return ["CFL_NOT_001", "CFL_STA_001", "CFL_STA_003"].includes(knownErrorOf(error) ?? "");
}

export function useCloudflareConnections(organizationId: string | null | undefined) {
  return useQuery({
    queryKey: CLOUDFLARE_CONNECTION_KEYS.list(organizationId ?? ""),
    queryFn: () => listCloudflareConnections(organizationId!),
    enabled: !!organizationId,
  });
}

/** Every write toasts its outcome and reloads the list, also after a stale refusal. */
function useCloudflareMutation<T>(
  organizationId: string,
  mutationFn: (variables: T) => Promise<unknown>,
  successKey: "createSuccess" | "updateSuccess" | "deleteSuccess"
) {
  const t = useTranslations("integrations.cloudflare");
  const queryClient = useQueryClient();
  const refreshList = () =>
    queryClient.invalidateQueries({ queryKey: CLOUDFLARE_CONNECTION_KEYS.list(organizationId) });

  return useMutation({
    mutationFn,
    onSuccess: () => {
      toast.success(t(successKey));
      // Returned so the mutation stays pending until the list has refetched.
      return refreshList();
    },
    onError: (error: Error) => {
      const code = knownErrorOf(error);
      toast.error(code ? t(`errors.${code}`) : error.message);
      if (isStaleCloudflareError(error)) return refreshList();
    },
  });
}

export function useCreateCloudflareConnection(organizationId: string) {
  return useCloudflareMutation(
    organizationId,
    (data: CloudflareConnectionRequest) => createCloudflareConnection(organizationId, data),
    "createSuccess"
  );
}

export function useUpdateCloudflareConnection(organizationId: string) {
  return useCloudflareMutation(
    organizationId,
    ({ connectionId, data }: { connectionId: string; data: CloudflareConnectionUpdate }) =>
      updateCloudflareConnection(organizationId, connectionId, data),
    "updateSuccess"
  );
}

export function useDeleteCloudflareConnection(organizationId: string) {
  return useCloudflareMutation(
    organizationId,
    (connectionId: string) => deleteCloudflareConnection(organizationId, connectionId),
    "deleteSuccess"
  );
}
