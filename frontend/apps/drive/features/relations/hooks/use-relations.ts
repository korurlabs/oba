"use client";

import { useQuery } from "@tanstack/react-query";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { getRelation, listRelations } from "../api";
import type { RelationQueryRequest } from "../schemas";
import { RELATION_KEYS } from "./query-keys";
import { useCanReadRelations } from "./use-can-read-relations";

/**
 * One page of relations of every type; waits for the organization and asks
 * nothing without Otak access, which the API requires.
 */
export function useRelations(params: RelationQueryRequest) {
  const organizationId = useOrganizationId();
  const canRead = useCanReadRelations();
  return useQuery({
    queryKey: RELATION_KEYS.list(organizationId ?? "", params),
    queryFn: () => listRelations(params),
    enabled: canRead && !!organizationId,
    // A new search keeps the current rows until its answer arrives, but never
    // the rows of an organization the user just left.
    placeholderData: (previous, previousQuery) =>
      previousQuery?.queryKey[1] === organizationId ? previous : undefined,
  });
}

/** One relation, to name the picked one; waits for the organization, an id and Otak access. */
export function useRelation(relationId: string) {
  const organizationId = useOrganizationId();
  const canRead = useCanReadRelations();
  return useQuery({
    queryKey: RELATION_KEYS.detail(organizationId ?? "", relationId),
    queryFn: () => getRelation(relationId),
    enabled: canRead && !!organizationId && relationId !== "",
  });
}
