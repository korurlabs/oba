"use client";

import { useQuery } from "@tanstack/react-query";

import { useIdentity } from "@/lib/identity/identity-context";

import { listAppAccess, listMembers } from "../api";

const KEYS = {
  members: (organizationId: string) => ["members", organizationId] as const,
};

/** The organization's members, for the names Skills shows next to user ids. */
export function useMembers() {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: [...KEYS.members(organization.organizationId), "list"],
    queryFn: () => listMembers(organization.organizationId),
  });
}

/**
 * The apps each member may open, for a choice among the people who can use an
 * app. The platform lists them to an OWNER or ADMIN only, so for anyone else
 * the query never runs.
 */
export function useAppAccess() {
  const { organization, can } = useIdentity();
  return useQuery({
    queryKey: [...KEYS.members(organization.organizationId), "app-access"],
    queryFn: () => listAppAccess(organization.organizationId),
    enabled: can("ADMIN"),
  });
}
