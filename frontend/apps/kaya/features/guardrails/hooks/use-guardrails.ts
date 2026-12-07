"use client";

import { useQuery } from "@tanstack/react-query";

import { useIdentity } from "@/lib/identity/identity-context";
import { VERSIONED_KEYS } from "@/lib/versioned-keys";

import { getGuardrail, listGuardrails } from "../api";

/** The server reads the guardrails of at most this many versions at once. */
export const GUARDRAIL_VERSIONS_MAX = 20;

/**
 * Under the kind lists, so a draft write or an approval reloads the cards and
 * the mappings with every other kind list.
 */
const KEYS = {
  list: (organizationId: string, versionIds: readonly string[]) =>
    [...VERSIONED_KEYS.kinds(organizationId), "guardrails", [...versionIds].sort()] as const,
  detail: (organizationId: string, id: string) =>
    [...VERSIONED_KEYS.kinds(organizationId), "guardrail", id] as const,
};

/** The guardrails of the named versions; disabled while none is named or too many are. */
export function useGuardrails(versionIds: readonly string[]) {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: KEYS.list(organization.organizationId, versionIds),
    queryFn: () => listGuardrails({ versionId: [...versionIds] }),
    enabled: versionIds.length > 0 && versionIds.length <= GUARDRAIL_VERSIONS_MAX,
  });
}

/** One guardrail with its per-pattern mappings; disabled until its id is known. */
export function useGuardrail(id: string) {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: KEYS.detail(organization.organizationId, id),
    queryFn: () => getGuardrail(id),
    enabled: !!id,
  });
}
