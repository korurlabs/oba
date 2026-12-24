"use client";

import { skipToken, useInfiniteQuery, useQueries, useQuery } from "@tanstack/react-query";
import { isApiError } from "@oba/shared/api/axios";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { mailCountsQuery, mailListQuery, mailQuery, membershipQuery } from "../lib/mail-queries";
import type { MailListFilter } from "../lib/mail-queries";
import { SharedMailboxSchema, type MailSummary } from "../schemas";
import { MAIL_KEYS } from "./query-keys";

/** The mail an older page was to start after has left the list. */
const LIST_HAS_CHANGED = "STW_NOT_002";

/** The mail of a folder or shared mailbox, as far as it was asked for; waits for the organization. */
export function useMails(filter: MailListFilter) {
  const organizationId = useOrganizationId();
  const query = useInfiniteQuery({
    ...mailListQuery(organizationId ?? "", filter),
    enabled: !!organizationId,
    // A new search keeps the rows of the same view until its answer arrives,
    // never those of another folder or of an organization the user just left.
    placeholderData: (previous, previousQuery) => {
      const [, previousOrganization, , previousFilter] = previousQuery?.queryKey ?? [];
      return previousOrganization === organizationId && previousFilter?.view === filter.view
        ? previous
        : undefined;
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
    /** Why the mail on screen is missing or old; a failed older page is told apart. */
    error: isFetchNextPageError ? null : error,
    refetch: () => void query.refetch(),
    older: {
      exists: hasNextPage,
      isLoading: isFetchingNextPage,
      hasFailed: isFetchNextPageError,
      load: () => void loadOlder(),
    },
  };
}
export type OlderMail = ReturnType<typeof useMails>["older"];

/** One whole mail; waits for the organization and a chosen mail. */
export function useMail(mailId: string | null) {
  const organizationId = useOrganizationId();
  return useQuery({
    ...mailQuery(organizationId ?? "", mailId ?? ""),
    enabled: !!organizationId && !!mailId,
  });
}

/** The numbers beside the menu's folders; waits for the organization. */
export function useMailCounts() {
  const organizationId = useOrganizationId();
  return useQuery({ ...mailCountsQuery(organizationId ?? ""), enabled: !!organizationId });
}

/** The shared mailboxes to offer: all but those the server says the user is not in. */
export function useSharedMailboxes() {
  const organizationId = useOrganizationId();
  const memberships = useQueries({
    queries: SharedMailboxSchema.options.map((mailbox) => ({
      ...membershipQuery(organizationId ?? "", mailbox),
      enabled: !!organizationId,
    })),
  });
  return SharedMailboxSchema.options.filter((_, index) => memberships[index]?.data !== false);
}

/** Whether this page saved the file in Drive; kept for as long as the page is open. */
export function useIsSavedToDrive(mailId: string, fileId: string): boolean {
  const organizationId = useOrganizationId() ?? "";
  const { data } = useQuery<boolean>({
    queryKey: MAIL_KEYS.savedFile(organizationId, mailId, fileId),
    queryFn: skipToken,
    gcTime: Infinity,
  });
  return data ?? false;
}
