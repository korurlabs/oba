"use client";

import { useCallback } from "react";
import {
  hashKey,
  skipToken,
  useQuery,
  useQueryClient,
  type Query,
  type QueryClient,
} from "@tanstack/react-query";

import { useDebounce } from "../../../hooks/use-debounce";
import type { ApiResponse } from "../../../schema";
import { listMentionedIn, listMentionTargets, resolveMentions } from "../api";
import { isAccessRefused } from "../lib/access-refused";
import { uniqueMentionKeys } from "../lib/mention-keys";
import {
  mentionSearchSchema,
  type MentionEntityType,
  type MentionKey,
  type MentionTarget,
  type MentionTargetParams,
} from "../schemas";
import { MENTION_KEYS } from "./query-keys";

/**
 * How long the search text must stay unchanged before it is sent. The suggestion
 * list waits as long to know whether its rows belong to the text typed so far.
 */
export const MENTION_SEARCH_DEBOUNCE_MS = 250;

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

/** An answer in the cache, with the number of refusals known when it was asked for. */
interface ResolvedAnswer {
  refusals: number;
  targets: MentionTarget[];
}

/** How often the server refused to resolve in this organization. The count only goes up. */
function readRefusals(queryClient: QueryClient, organizationId: string): number {
  return queryClient.getQueryData<number>(MENTION_KEYS.resolveRefusals(organizationId)) ?? 0;
}

/**
 * Makes the other lists of the organization ask again after a success, when they
 * hold an answer from before the last refusal or were refused themselves. A list
 * that is up to date is left alone, so that lists cannot keep waking each other.
 */
function refreshOutdatedAnswers(
  queryClient: QueryClient,
  organizationId: string,
  answeredHash: string,
  refusals: number
): void {
  void queryClient.invalidateQueries(
    {
      queryKey: MENTION_KEYS.resolveAll(organizationId),
      predicate: ({ queryHash, state }) => {
        if (queryHash === answeredHash) {
          return false;
        }
        const answer = state.data as ResolvedAnswer | undefined;
        return answer === undefined ? isAccessRefused(state.error) : answer.refusals < refusals;
      },
    },
    // A request that already runs is not started a second time.
    { cancelRefetch: false }
  );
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
 *
 * While the answer for other items loads, `data` keeps the earlier answer of the
 * same organization. After a 401 or 403 the member may have lost access, so
 * every answer of the organization from before it stays hidden, in every list,
 * until those same items are answered again.
 */
export function useResolveMentions(organizationId: string, items: readonly MentionKey[]) {
  const queryClient = useQueryClient();
  const keys = uniqueMentionKeys(items);
  const queryKey = MENTION_KEYS.resolve(organizationId, keys);

  // Observed before the resolve query, because a query keeps the longest `gcTime`
  // it has seen: an entry that only `setQueryData` made would be dropped after
  // the default time, and answers from before a refusal would show again.
  const { data: refusals = 0 } = useQuery<number>({
    queryKey: MENTION_KEYS.resolveRefusals(organizationId),
    queryFn: skipToken,
    gcTime: Infinity,
  });

  // Both functions must change with the count and the organization. For the same
  // `placeholderData` function React Query reuses the placeholder it holds and
  // skips `select`, which would keep an answer that may no longer be shown.
  const selectTargets = useCallback(
    (answer: ResolvedAnswer): MentionTarget[] | undefined =>
      answer.refusals === refusals ? answer.targets : undefined,
    // eslint-disable-next-line react-hooks/exhaustive-deps -- reason: rebuilt together with the placeholder function below
    [organizationId, refusals]
  );
  const keepEarlierAnswer = useCallback(
    (
      previous: ResolvedAnswer | undefined,
      previousQuery: Query<ResolvedAnswer, Error, ResolvedAnswer, typeof queryKey> | undefined
    ): ResolvedAnswer | undefined =>
      previousQuery?.queryKey[2] === organizationId && previous?.refusals === refusals
        ? previous
        : undefined,
    [organizationId, refusals]
  );

  const cached = queryClient.getQueryData<ResolvedAnswer>(queryKey);
  const isOutdated = cached !== undefined && cached.refusals !== refusals;

  return useQuery<ResolvedAnswer, Error, MentionTarget[] | undefined, typeof queryKey>({
    queryKey,
    queryFn: async () => {
      const refusalsAtStart = readRefusals(queryClient, organizationId);
      const targets: MentionTarget[] = [];
      try {
        for (let start = 0; start < keys.length; start += MENTION_RESOLVE_LIMIT) {
          const part = keys.slice(start, start + MENTION_RESOLVE_LIMIT);
          targets.push(...requireData(await resolveMentions(organizationId, part)));
        }
      } catch (error) {
        if (isAccessRefused(error)) {
          queryClient.setQueryData<number>(
            MENTION_KEYS.resolveRefusals(organizationId),
            (count = 0) => count + 1
          );
        }
        throw error;
      }
      if (readRefusals(queryClient, organizationId) === refusalsAtStart) {
        refreshOutdatedAnswers(queryClient, organizationId, hashKey(queryKey), refusalsAtStart);
      }
      return { refusals: refusalsAtStart, targets };
    },
    enabled: organizationId !== "" && keys.length > 0,
    select: selectTargets,
    placeholderData: keepEarlierAnswer,
    // Only set when needed: an explicit undefined would override the default of the client.
    ...(isOutdated ? { staleTime: 0 } : {}),
  });
}
