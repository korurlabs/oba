"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { getKeyPrefixes, updateKeyPrefixes } from "../api";
import type { KeySequencePrefixesUpdateRequest } from "../schemas";
import { APP_SETTING_KEYS } from "./query-keys";

/**
 * Query keys live in the boundary-safe `./query-keys` module (no "use client").
 * Re-exported here for client consumers.
 */
export { APP_SETTING_KEYS };

/**
 * The key prefixes of the organization, one per kind. `enabled` lets a view
 * that shows them only to some viewers send no request for the others.
 */
export function useKeyPrefixes(organizationId: string | null | undefined, enabled: boolean) {
  return useQuery({
    queryKey: APP_SETTING_KEYS.keyPrefixes(organizationId ?? ""),
    queryFn: () => getKeyPrefixes(organizationId!),
    enabled: !!organizationId && enabled,
  });
}

/**
 * Saves the prefixes given in one request; kinds left out keep theirs. A
 * refusal, such as a 422 for an invalid prefix, is toasted with the API's text.
 */
export function useUpdateKeyPrefixes(organizationId: string) {
  const t = useTranslations("appSettings.kazan");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (data: KeySequencePrefixesUpdateRequest) => updateKeyPrefixes(organizationId, data),
    onSuccess: (response) => {
      toast.success(t("updateSuccess"));
      // The answer lists every prefix in force, so the forms and the overview show it at once.
      queryClient.setQueryData(APP_SETTING_KEYS.keyPrefixes(organizationId), response);
      return queryClient.invalidateQueries({
        queryKey: APP_SETTING_KEYS.keyPrefixes(organizationId),
      });
    },
    onError: (error: Error) => {
      toast.error(error.message || t("updateError"));
    },
  });
}
