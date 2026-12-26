"use client";

import { useEffect } from "react";
import type { UseQueryResult } from "@tanstack/react-query";

/** The part of a list's answer and query state that tells which pages exist. */
type PagedQuery = Pick<
  UseQueryResult<{ pagination?: { totalPages: number } }>,
  "data" | "isFetching" | "isPlaceholderData"
>;

/**
 * Takes the user of a paged list to its last page when the URL names a later
 * one, such as from an old link or after the last file of a page moved away.
 * The URL is replaced, so Back does not return to the page that is not there.
 *
 * Only a finished answer to this very page counts: rows kept from the page
 * before or from the cache may count pages that have come or gone since. It
 * only ever goes down and stops at the first page, so a list that shrinks
 * meanwhile, or that is empty, cannot send it round in circles.
 *
 * Returns whether the page is past the last one, so the list can wait instead
 * of calling itself empty.
 */
export function useExistingPage(
  page: number,
  list: PagedQuery,
  setPage: (values: { page: number }, options: { history: "replace" }) => Promise<unknown>
): boolean {
  const pagination = list.isPlaceholderData ? undefined : list.data?.pagination;
  const lastPage = pagination ? Math.max(1, pagination.totalPages) : null;
  const isPastEnd = lastPage !== null && page > lastPage;
  const isAnswered = !list.isFetching;

  useEffect(() => {
    if (isPastEnd && isAnswered) void setPage({ page: lastPage }, { history: "replace" });
  }, [isPastEnd, isAnswered, lastPage, setPage]);

  return isPastEnd;
}
