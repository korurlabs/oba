import type { QueryClient } from "@tanstack/react-query";
import { SharedMailboxSchema } from "../schemas";
import {
  mailCountsQuery,
  mailListQuery,
  mailQuery,
  membershipQuery,
  type MailListFilter,
} from "./mail-queries";

/**
 * Notes a failed prefetch: the page still renders, and its hook asks again in
 * the browser. Only the reason is logged, because the whole error holds the
 * request with the user's access token.
 */
async function attempt(what: string, load: Promise<unknown>): Promise<void> {
  try {
    await load;
  } catch (error) {
    const reason = error instanceof Error ? error.message : typeof error;
    console.error(`[mail] ${what} prefetch failed, the client will refetch:`, reason);
  }
}

/** Server-side prefetch of what the menu shows: its numbers and the shared mailboxes of the user. */
export async function prefetchMailMenu(queryClient: QueryClient, owner: string): Promise<void> {
  await Promise.all([
    attempt("counts", queryClient.fetchQuery(mailCountsQuery(owner))),
    ...SharedMailboxSchema.options.map((mailbox) =>
      attempt(mailbox, queryClient.fetchQuery(membershipQuery(owner, mailbox)))
    ),
  ]);
}

/**
 * Server-side prefetch of a mail list and of the mail open beside it, the
 * picked one or else the first.
 */
export async function prefetchMails(
  queryClient: QueryClient,
  owner: string,
  filter: MailListFilter,
  pickedId: string | null
): Promise<void> {
  const open = async (mailId: string) => {
    const query = mailQuery(owner, mailId);
    await attempt("mail", queryClient.fetchQuery(query));
    // Whether the user is free depends on their time zone, which only the browser knows.
    const opened = queryClient.getQueryData(query.queryKey);
    if (opened?.data?.invitation) queryClient.removeQueries({ queryKey: query.queryKey });
  };
  const list = queryClient.fetchInfiniteQuery(mailListQuery(owner, filter));
  if (pickedId) {
    await Promise.all([attempt("list", list), open(pickedId)]);
    return;
  }
  await attempt("list", list);
  const cached = queryClient.getQueryData(mailListQuery(owner, filter).queryKey);
  const first = cached?.pages[0]?.data?.items[0];
  if (first) await open(first.id);
}
