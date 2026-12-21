import type { RelationQueryRequest } from "../schemas";

/**
 * Query keys of the relations. Every key starts with the organization, so
 * the answers of one organization never show under another. Kept out of the
 * "use client" hook file so a server page can prefetch under the exact keys
 * the hooks read.
 */
export const RELATION_KEYS = {
  all: (organizationId: string) => ["relations", organizationId] as const,
  lists: (organizationId: string) => [...RELATION_KEYS.all(organizationId), "list"] as const,
  list: (organizationId: string, params: RelationQueryRequest) =>
    [...RELATION_KEYS.lists(organizationId), params] as const,
  detail: (organizationId: string, relationId: string) =>
    [...RELATION_KEYS.all(organizationId), "detail", relationId] as const,
};
