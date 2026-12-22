"use client";

import { useQuery } from "@tanstack/react-query";

import { useDebounce } from "../../../hooks/use-debounce";
import type { ApiResponse } from "../../../schema";
import { listMentionedIn, listMentionTargets, resolveMentions } from "../api";
import { uniqueMentionKeys } from "../lib/mention-keys";
import {
  mentionSearchSchema,
  type MentionEntityType,
  type MentionKey,
  type MentionTarget,
  type MentionTargetParams,
} from "../schemas";
import { MENTION_KEYS } from "./query-keys";

/** How long the search text must stay unchanged before it is sent. */
const MENTION_SEARCH_DEBOUNCE_MS = 250;

/** The most items the server resolves in one request. */
const MENTION_RESOLVE_LIMIT = 100;

/**
 * The list an answer holds. An answer without data fails the query, because
 * showing it as an empty list would tell the member that nothing was found.
 */
function requireData<T>(response: ApiResponse<T>): T {
  if (!response.data) {
    throw new Error("The mentions answer holds no data");
  }
  return response.data;
}

/**
 * The items that mention one item, newest first. The caller shows the error
 * state, and must not log the error object: the cause of an `ApiError` carries
 * the request with its bearer token.
 */
export function useMentionedIn(organizationId: string, type: MentionEntityType, id: string) {
  return useQuery({
    queryKey: MENTION_KEYS.mentionedIn(organizationId, type, id),
    queryFn: async () => requireData(await listMentionedIn(organizationId, { type, id })),
    enabled: organizationId !== "" && id !== "",
  });
}

/** Each type once, in a fixed order. An empty list means every type, as does no list. */
function normalizedTypes(types: MentionTargetParams["types"]): MentionEntityType[] | undefined {
  if (types === undefined || types.length === 0) {
    return undefined;
  }
  return [...new Set(types)].sort();
}

/**
 * The items the member can mention that match the search text, which may be
 * passed on every key press. Text the server would refuse is not sent.
 *
 * Read `isLoading` for the loading state, not `isPending`: `isPending` stays
 * true while the text is too short to search, when nothing is being fetched.
 *
 * The results are not filtered again here, because an item can match on text
 * that is not its label. The caller shows the error state, and must not log the
 * error object: the cause of an `ApiError` carries the bearer token.
 */
export function useMentionTargets(organizationId: string, params: MentionTargetParams) {
  const search = params.search.trim();
  // Only the text is debounced: the debounce compares by identity, and callers
  // pass a new params object on every render.
  const { debouncedValue: debouncedSearch } = useDebounce(search, MENTION_SEARCH_DEBOUNCE_MS);
  const active =
    organizationId !== "" &&
    mentionSearchSchema.safeParse(search).success &&
    mentionSearchSchema.safeParse(debouncedSearch).success;
  const request: MentionTargetParams = {
    // A disabled query still returns the cached answer of its key, so cleared
    // text needs a key of its own to stop showing the old results.
    search: active ? debouncedSearch : "",
    types: normalizedTypes(params.types),
    amount: params.amount,
  };

  return useQuery({
    queryKey: MENTION_KEYS.targets(organizationId, request),
    queryFn: async () => requireData(await listMentionTargets(organizationId, request)),
    enabled: active,
  });
}

/**
 * The current label and link of each item. Items the member cannot read, and
 * items with an unknown type or a malformed id, are missing from the result.
 * This is a query although it posts, because the request only reads.
 *
 * More items than one request may hold are sent in parts, one after another, so
 * that a long text does not start many requests at once. A failed part fails
 * the whole query, because a partial result would look like unreadable items.
 * The caller shows the error state, and must not log the error object: the
 * cause of an `ApiError` carries the bearer token.
 */
export function useResolveMentions(organizationId: string, items: readonly MentionKey[]) {
  const keys = uniqueMentionKeys(items);

  return useQuery({
    queryKey: MENTION_KEYS.resolve(organizationId, keys),
    queryFn: async (): Promise<MentionTarget[]> => {
      const targets: MentionTarget[] = [];
      for (let start = 0; start < keys.length; start += MENTION_RESOLVE_LIMIT) {
        const part = keys.slice(start, start + MENTION_RESOLVE_LIMIT);
        targets.push(...requireData(await resolveMentions(organizationId, part)));
      }
      return targets;
    },
    enabled: organizationId !== "" && keys.length > 0,
  });
}
