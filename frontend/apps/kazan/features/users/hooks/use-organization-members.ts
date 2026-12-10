"use client";

import { useQuery } from "@tanstack/react-query";
import { useSession } from "next-auth/react";
import { listOrganizationMembers } from "../api";

/** Query keys of the organization members, under the same root the other apps use for them. */
export const MEMBER_KEYS = {
  all: ["organizationMembers"] as const,
  list: (organizationId: string) => [...MEMBER_KEYS.all, "list", organizationId] as const,
};

/**
 * The members of the selected organization: the session default, the one
 * the API client sends as `X-Organization-ID`. Unlike `useOrganizationUsers`,
 * which lists the colleagues of every organization the user belongs to, this
 * list holds only people the selected organization's records may name.
 */
export function useOrganizationMembers({ enabled = true }: { enabled?: boolean } = {}) {
  const { data: session } = useSession();
  const organizationId = session?.user?.defaultOrganizationId ?? null;
  return useQuery({
    queryKey: MEMBER_KEYS.list(organizationId ?? ""),
    queryFn: () => listOrganizationMembers(organizationId!),
    enabled: enabled && !!organizationId,
  });
}
