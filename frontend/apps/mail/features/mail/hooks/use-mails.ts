"use client";

import { skipToken, useInfiniteQuery, useQueries, useQuery } from "@tanstack/react-query";
import { isApiError } from "@oba/shared/api/axios";
import { mailCountsQuery, mailListQuery, mailQuery, membershipQuery } from "../lib/mail-queries";
import type { MailListFilter } from "../lib/mail-queries";
import { SharedMailboxSchema, type MailSummary } from "../schemas";
import { MAIL_KEYS } from "./query-keys";
import { useMailOwner } from "./use-mail-owner";

/** The mail an older page was to start after has left the list. */
const LIST_HAS_CHANGED = "STW_NOT_002";

/** The mail of a folder or shared mailbox, as far as it was asked for; waits for the organization. */
export function useMails(filter: MailListFilter) {
  const owner = useMailOwner();
  const query = useInfiniteQuery({
    ...mailListQuery(owner ?? "", filter),
    enabled: !!owner,
    // A new search keeps the rows of the same view until its answer arrives,
    // never those of another folder or of an owner the page just left.
    placeholderData: (previous, previousQuery) => {
      const [, previousOwner, , previousFilter] = previousQuery?.queryKey ?? [];
      return previousOwner === owner && previousFilter?.view === filter.view ? previous : undefined;
    },
  });
  const { data, error, isFetchNextPageError, hasNextPage, isFetchingNextPage } = query;

  const loadOlder = async () => {
    const answer = await query.fetchNextPage();
    // Asked again from the top, the list has a last mail to continue after.
    if (isApiError(answer.error, LIST_HAS_CHANGED)) await query.refetch();
  };

  return {
    /** Undefined until the first answer. */
    mails: data?.pages.flatMap((page): MailSummary[] => page.data?.items ?? []),
    /** Whether the mail on screen still is the answer to the search before this one. */
    isPreviousSearch: query.isPlaceholderData,
    /** Why the mail on screen is missing or old; a failed older page is told apart. */
    error: isFetchNextPageError ? null : error,
    refetch: () => void query.refetch(),
    older: {
      exists: hasNextPage,
      isLoading: isFetchingNextPage,
      /** Why the last request for it failed; null after one that did not. */
      error: isFetchNextPageError ? error : null,
      load: () => void loadOlder(),
    },
  };
}
export type OlderMail = ReturnType<typeof useMails>["older"];

/** One whole mail; waits for the organization and a chosen mail. */
export function useMail(mailId: string | null) {
  const owner = useMailOwner();
  return useQuery({
    ...mailQuery(owner ?? "", mailId ?? ""),
    enabled: !!owner && !!mailId,
  });
}

/** The numbers beside the menu's folders; waits for the organization. */
export function useMailCounts() {
  const owner = useMailOwner();
  return useQuery({ ...mailCountsQuery(owner ?? ""), enabled: !!owner });
}

/** The shared mailboxes to offer: all but those the server says the user is not in. */
export function useSharedMailboxes() {
  const owner = useMailOwner();
  const memberships = useQueries({
    queries: SharedMailboxSchema.options.map((mailbox) => ({
      ...membershipQuery(owner ?? "", mailbox),
      enabled: !!owner,
    })),
  });
  return SharedMailboxSchema.options.filter((_, index) => memberships[index]?.data !== false);
}

/** Whether this page saved the file in Drive; kept for as long as the page is open. */
export function useIsSavedToDrive(mailId: string, fileId: string): boolean {
  const owner = useMailOwner() ?? "";
  const { data } = useQuery<boolean>({
    queryKey: MAIL_KEYS.savedFile(owner, mailId, fileId),
    queryFn: skipToken,
    gcTime: Infinity,
  });
  return data ?? false;
}
