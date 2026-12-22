"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { getEmailPolicy, updateEmailPolicy } from "../api";
import type { OrganizationEmailPolicyRequest } from "../schemas";
import { EMAIL_POLICY_KEYS } from "./query-keys";

/**
 * Query keys live in the boundary-safe `./query-keys` module (no "use client").
 * Re-exported here for client consumers.
 */
export { EMAIL_POLICY_KEYS };

/**
 * The organization's e-mail policy. Only an OWNER or ADMIN may read it, so a
 * caller passes `enabled: false` for anyone else rather than draw a 403.
 */
export function useEmailPolicy(organizationId: string | null | undefined, enabled = true) {
  return useQuery({
    queryKey: EMAIL_POLICY_KEYS.detail(organizationId ?? ""),
    queryFn: () => getEmailPolicy(organizationId!),
    enabled: !!organizationId && enabled,
  });
}

export function useUpdateEmailPolicy(organizationId: string) {
  const t = useTranslations("organization");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (data: OrganizationEmailPolicyRequest) => updateEmailPolicy(organizationId, data),
    onSuccess: () => {
      toast.success(t("emailPolicy.updateSuccess"));
      // Returned so the mutation stays pending until the policy has refetched.
      return queryClient.invalidateQueries({ queryKey: EMAIL_POLICY_KEYS.detail(organizationId) });
    },
    onError: (error: Error) => {
      toast.error(error.message || t("emailPolicy.updateError"));
    },
  });
}
