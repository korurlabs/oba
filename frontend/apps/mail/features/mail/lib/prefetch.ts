import type { QueryClient } from "@tanstack/react-query";
import { getMailCounts, listMails } from "../api";
import { MAIL_KEYS } from "../hooks/query-keys";
import type { MailListRequest } from "../schemas";

/**
 * Server-side prefetch of the numbers in the menu, under the key and with the
 * api function `useMailCounts` uses. Best-effort: on failure the error is
 * logged and the client hook fetches on mount.
 */
export async function prefetchMailCounts(
  queryClient: QueryClient,
  organizationId: string
): Promise<void> {
  try {
    queryClient.setQueryData(MAIL_KEYS.counts(organizationId), await getMailCounts());
  } catch (error) {
    console.error("[mail] counts prefetch failed, the client will refetch:", error);
  }
}

/**
 * Server-side prefetch of a mail list, under the key and with the api
 * function `useMails` uses. Best-effort: on failure the error is logged and
 * the client hook fetches on mount.
 */
export async function prefetchMails(
  queryClient: QueryClient,
  organizationId: string,
  request: MailListRequest
): Promise<void> {
  try {
    queryClient.setQueryData(MAIL_KEYS.list(organizationId, request), await listMails(request));
  } catch (error) {
    console.error("[mail] list prefetch failed, the client will refetch:", error);
  }
}
