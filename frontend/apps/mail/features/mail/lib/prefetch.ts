import type { QueryClient } from "@tanstack/react-query";
import { getMail, getMailCounts, listMails } from "../api";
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
 * Server-side prefetch of a mail list and of the mail open beside it, the
 * picked one or else the first, under the keys and with the api functions
 * `useMails` and `useMail` use. Best-effort: on failure the error is logged and
 * the client hook fetches on mount.
 */
export async function prefetchMails(
  queryClient: QueryClient,
  organizationId: string,
  request: MailListRequest,
  pickedId: string | null
): Promise<void> {
  try {
    const list = await listMails(request);
    queryClient.setQueryData(MAIL_KEYS.list(organizationId, request), list);
    const openId = pickedId ?? list.data?.[0]?.id;
    if (openId) {
      queryClient.setQueryData(MAIL_KEYS.detail(organizationId, openId), await getMail(openId));
    }
  } catch (error) {
    console.error("[mail] list prefetch failed, the client will refetch:", error);
  }
}
