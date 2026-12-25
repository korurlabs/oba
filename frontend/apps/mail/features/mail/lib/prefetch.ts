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
 * Gives the first HTML its data and never more than that. The mail functions
 * still answer from the sample: the server holds it untouched, while the
 * user's changes live only in the browser. Marked as old, the server's data
 * never replaces what the browser holds, and the browser asks again at once.
 */
const FIRST_RENDER_ONLY = { updatedAt: 0 };

function markFirstRenderOnly(queryClient: QueryClient): void {
  for (const query of queryClient.getQueryCache().getAll()) {
    if (query.state.data === undefined) continue;
    queryClient.setQueryData(query.queryKey, query.state.data, FIRST_RENDER_ONLY);
  }
}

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
  markFirstRenderOnly(queryClient);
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
  const open = (mailId: string) =>
    attempt("mail", queryClient.fetchQuery(mailQuery(owner, mailId)));
  const list = queryClient.fetchInfiniteQuery(mailListQuery(owner, filter));
  if (pickedId) {
    await Promise.all([attempt("list", list), open(pickedId)]);
  } else {
    await attempt("list", list);
    const cached = queryClient.getQueryData(mailListQuery(owner, filter).queryKey);
    const first = cached?.pages[0]?.data?.items[0];
    if (first) await open(first.id);
  }
  markFirstRenderOnly(queryClient);
}
