"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import {
  createApnsRequest,
  createAppleConnection,
  deleteAppleConnection,
  getAbmCertificate,
  listAppleConnections,
  uploadAbmToken,
  uploadApnsCertificate,
} from "../api";
import {
  ABM_CERTIFICATE_FILE_NAME,
  APNS_REQUEST_FILE_NAME,
  knownAppleErrorOf,
} from "../lib/apple-errors";
import { saveTextFile } from "../lib/save-file";
import { APPLE_CONNECTION_KEYS } from "./query-keys";

export { APPLE_CONNECTION_KEYS };

type AppleTranslator = ReturnType<typeof useTranslations<"integrations.apple">>;

/**
 * The toast text of a refused request: the code's own sentence when it has
 * one, else the client's message, else the action's fallback.
 */
function errorText(
  t: AppleTranslator,
  error: Error,
  fallbackKey:
    | "createError"
    | "downloadError"
    | "uploadError"
    | "apnsRequestError"
    | "apnsUploadError"
    | "deleteError"
) {
  const code = knownAppleErrorOf(error);
  if (code) return t(`errors.${code}`);
  return error.message || t(fallbackKey);
}

/** The organization's connection, at most one, as a list. */
export function useAppleConnections(organizationId: string | null | undefined) {
  return useQuery({
    queryKey: APPLE_CONNECTION_KEYS.list(organizationId ?? ""),
    queryFn: () => listAppleConnections(organizationId!),
    enabled: !!organizationId,
  });
}

/**
 * Creates the organization's connection. When another admin created one
 * first the API answers `APL_STA_001`; the list refetches so the page shows it.
 */
export function useCreateAppleConnection(organizationId: string) {
  const t = useTranslations("integrations.apple");
  const queryClient = useQueryClient();
  const refreshList = () =>
    queryClient.invalidateQueries({ queryKey: APPLE_CONNECTION_KEYS.list(organizationId) });

  return useMutation({
    mutationFn: () => createAppleConnection(organizationId),
    onSuccess: () => {
      toast.success(t("createSuccess"));
      // Returned so the mutation stays pending until the list has refetched.
      return refreshList();
    },
    onError: (error: Error) => {
      toast.error(errorText(t, error, "createError"));
      if (knownAppleErrorOf(error) === "APL_STA_001") return refreshList();
    },
  });
}

/** Fetches the Apple Business certificate and saves it as a PEM file. */
export function useDownloadAbmCertificate(organizationId: string) {
  const t = useTranslations("integrations.apple");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async (connectionId: string) => {
      const pem = await getAbmCertificate(organizationId, connectionId);
      saveTextFile(ABM_CERTIFICATE_FILE_NAME, pem, "application/x-pem-file");
    },
    onError: (error: Error) => {
      console.error(
        "[apple-connection] the Apple Business certificate could not be downloaded:",
        error
      );
      toast.error(errorText(t, error, "downloadError"));
      if (knownAppleErrorOf(error) === "APL_NOT_001") {
        return queryClient.invalidateQueries({
          queryKey: APPLE_CONNECTION_KEYS.list(organizationId),
        });
      }
    },
  });
}

/**
 * Uploads the server token. The API proves it with Apple before it replaces
 * the stored one, so a refusal leaves the connection as it was.
 */
export function useUploadAbmToken(organizationId: string) {
  const t = useTranslations("integrations.apple");
  const queryClient = useQueryClient();
  const refreshList = () =>
    queryClient.invalidateQueries({ queryKey: APPLE_CONNECTION_KEYS.list(organizationId) });

  return useMutation({
    mutationFn: ({ connectionId, file }: { connectionId: string; file: File }) =>
      uploadAbmToken(organizationId, connectionId, file),
    onSuccess: () => {
      toast.success(t("uploadSuccess"));
      return refreshList();
    },
    onError: (error: Error) => {
      toast.error(errorText(t, error, "uploadError"));
      if (knownAppleErrorOf(error) === "APL_NOT_001") return refreshList();
    },
  });
}

/**
 * Fetches a new push certificate request and saves it as a text file. The API
 * keeps the new key pending beside the active one, so the list refetches to
 * show that a request waits for its certificate.
 */
export function useDownloadApnsRequest(organizationId: string) {
  const t = useTranslations("integrations.apple");
  const queryClient = useQueryClient();
  const refreshList = () =>
    queryClient.invalidateQueries({ queryKey: APPLE_CONNECTION_KEYS.list(organizationId) });

  return useMutation({
    mutationFn: async (connectionId: string) => {
      const request = await createApnsRequest(organizationId, connectionId);
      saveTextFile(APNS_REQUEST_FILE_NAME, request, "text/plain");
    },
    onSuccess: () => refreshList(),
    onError: (error: Error) => {
      console.error("[apple-connection] the push certificate request could not be made:", error);
      toast.error(errorText(t, error, "apnsRequestError"));
      if (knownAppleErrorOf(error) === "APL_NOT_001") return refreshList();
    },
  });
}

/**
 * Uploads the push certificate. The API makes it active only when it belongs
 * to the pending key and keeps the connection's topic, so a refusal leaves the
 * active certificate as it was.
 */
export function useUploadApnsCertificate(organizationId: string) {
  const t = useTranslations("integrations.apple");
  const queryClient = useQueryClient();
  const refreshList = () =>
    queryClient.invalidateQueries({ queryKey: APPLE_CONNECTION_KEYS.list(organizationId) });

  return useMutation({
    mutationFn: ({ connectionId, file }: { connectionId: string; file: File }) =>
      uploadApnsCertificate(organizationId, connectionId, file),
    onSuccess: () => {
      toast.success(t("apnsUploadSuccess"));
      return refreshList();
    },
    onError: (error: Error) => {
      toast.error(errorText(t, error, "apnsUploadError"));
      // The connection is gone, or its pending request is (another admin
      // uploaded first): the page reloads to show what is left.
      const code = knownAppleErrorOf(error);
      if (code === "APL_NOT_001" || code === "APL_STA_004") return refreshList();
    },
  });
}

/**
 * Deletes the connection with every key it holds. While a Mac of the
 * organization is enrolled the API refuses with `APL_STA_002`, and the toast
 * says why, so the admin knows to unenroll the Macs first.
 */
export function useDeleteAppleConnection(organizationId: string) {
  const t = useTranslations("integrations.apple");
  const queryClient = useQueryClient();
  const refreshList = () =>
    queryClient.invalidateQueries({ queryKey: APPLE_CONNECTION_KEYS.list(organizationId) });

  return useMutation({
    mutationFn: (connectionId: string) => deleteAppleConnection(organizationId, connectionId),
    onSuccess: () => {
      toast.success(t("deleteSuccess"));
      return refreshList();
    },
    onError: (error: Error) => {
      toast.error(errorText(t, error, "deleteError"));
      // Someone else deleted it first: the page shows the empty state all the same.
      if (knownAppleErrorOf(error) === "APL_NOT_001") return refreshList();
    },
  });
}
