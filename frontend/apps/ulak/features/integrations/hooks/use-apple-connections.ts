"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { createAppleConnection, listAppleConnections } from "../api";
import { knownAppleErrorOf } from "../lib/apple-errors";
import { APPLE_CONNECTION_KEYS } from "./query-keys";

export { APPLE_CONNECTION_KEYS };

type AppleTranslator = ReturnType<typeof useTranslations<"integrations.apple">>;

/**
 * The toast text of a refused request: the code's own sentence when it has
 * one, else the client's message, else the action's fallback.
 */
function errorText(t: AppleTranslator, error: Error, fallbackKey: "createError") {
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
