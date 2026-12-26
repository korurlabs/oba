"use client";

import { skipToken, useInfiniteQuery, useQueries, useQuery } from "@tanstack/react-query";
import { isApiError } from "@oba/shared/api/axios";
import { downloadFile } from "../api";
import { calendarFileOf, isCancelledCalendar } from "../lib/calendar-file";
import { mailCountsQuery, mailListQuery, mailQuery, membershipQuery } from "../lib/mail-queries";
import type { MailListFilter } from "../lib/mail-queries";
import { SharedMailboxSchema, type Mail, type MailSummary } from "../schemas";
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

/** Refusals that say the user may not open the mailbox now: no access, no organization, removed. */
const SHUT_STATUSES = [403, 404];

/**
 * The shared mailboxes to offer: all but those the server says the user is
 * not in or may not open. Without an organization there is none to offer, and a
 * refusal outweighs an earlier answer that let the user in.
 */
export function useSharedMailboxes() {
  const owner = useMailOwner();
  const memberships = useQueries({
    queries: SharedMailboxSchema.options.map((mailbox) => ({
      ...membershipQuery(owner ?? "", mailbox),
      enabled: !!owner,
    })),
  });
  if (!owner) return [];
  return SharedMailboxSchema.options.filter((_, index) => {
    const membership = memberships[index];
    const isShut =
      isApiError(membership?.error) && SHUT_STATUSES.includes(membership.error.status ?? 0);
    return membership?.data !== false && !isShut;
  });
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

/**
 * Whether the event of a mail with a calendar file was cancelled. The API
 * gives such a mail no invitation and says nothing of the cancel, so the page
 * reads the calendar file itself. Null for a mail without one to read, or
 * while it is read; `error` says why it could not be read.
 */
export function useCancelledEvent({ id, invitation, attachments }: Mail) {
  const owner = useMailOwner() ?? "";
  // A mail that can still be answered is no cancel.
  const file = invitation ? null : calendarFileOf(attachments);
  const query = useQuery({
    queryKey: MAIL_KEYS.calendarState(owner, id, file?.id ?? ""),
    queryFn: file
      ? async () =>
          isCancelledCalendar(await (await downloadFile({ mailId: id, fileId: file.id })).text())
      : skipToken,
    staleTime: Infinity,
  });
  return { isCancelled: query.data ?? null, error: query.error, retry: () => void query.refetch() };
}
