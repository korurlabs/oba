import { infiniteQueryOptions, queryOptions } from "@tanstack/react-query";
import { isApiError } from "@oba/shared/api/axios";
import { getMail, getMailCounts, listMails } from "../api";
import { MAIL_KEYS } from "../hooks/query-keys";
import type { MailView, SharedMailbox } from "../schemas";
import { MAILBOX_NOT_FOUND } from "./mail-problem";

/*
 * The queries of Mail, kept out of the "use client" hook file so a server page
 * prefetches exactly what the hooks read.
 */

export type MailListFilter = { view: MailView; search: string | undefined };

/** New mail is not announced to the page, so a page in view asks for it. */
const REFRESH = { refetchInterval: 60_000, refetchOnWindowFocus: true } as const;

/** A mail list, page by page. */
export function mailListQuery(organizationId: string, filter: MailListFilter) {
  return infiniteQueryOptions({
    queryKey: MAIL_KEYS.list(organizationId, filter),
    queryFn: ({ pageParam }) => listMails({ ...filter, before: pageParam }),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: ({ data }) => (data?.hasOlder ? data.items.at(-1)?.id : undefined),
    ...REFRESH,
  });
}

export function mailQuery(organizationId: string, mailId: string) {
  return queryOptions({
    queryKey: MAIL_KEYS.detail(organizationId, mailId),
    queryFn: () => getMail(mailId),
  });
}

export function mailCountsQuery(organizationId: string) {
  return queryOptions({
    queryKey: MAIL_KEYS.counts(organizationId),
    queryFn: getMailCounts,
    ...REFRESH,
  });
}

/** Whether the user is in a shared mailbox, which the API tells only by refusing its list. */
export function membershipQuery(organizationId: string, mailbox: SharedMailbox) {
  return queryOptions({
    queryKey: MAIL_KEYS.membership(organizationId, mailbox),
    queryFn: async () => {
      try {
        await listMails({ view: mailbox, limit: 1 });
        return true;
      } catch (error) {
        if (isApiError(error, MAILBOX_NOT_FOUND)) return false;
        throw error;
      }
    },
    staleTime: 10 * 60_000,
  });
}
