import type { QueryClient } from "@tanstack/react-query";
import { MENTION_KEYS } from "../hooks/query-keys";
import type { MentionEntityType } from "../schemas";
import { listMentionedIn } from "./index";

/**
 * Server-side prefetch of the items that mention one item, under the key and
 * with the api function `useMentionedIn` uses, so the "Mentioned in" panel
 * renders with its list in the first HTML payload.
 *
 * Best-effort: only an answer with data is cached, unwrapped as the hook
 * caches it; otherwise the cache stays empty and the hook fetches on mount.
 * The log names only the error's name and message, never the error object,
 * because the cause of an `ApiError` carries the request with its bearer token.
 *
 * @param logPrefix names the calling page in the server log, e.g. "relation-page".
 */
export async function prefetchMentionedIn(
  queryClient: QueryClient,
  organizationId: string,
  type: MentionEntityType,
  id: string,
  logPrefix: string
): Promise<void> {
  try {
    const response = await listMentionedIn(organizationId, { type, id });
    if (response.data) {
      queryClient.setQueryData(MENTION_KEYS.mentionedIn(organizationId, type, id), response.data);
      return;
    }
    console.error(`[${logPrefix}] mentions prefetch failed, client will refetch:`, response.message);
  } catch (error) {
    const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
    console.error(`[${logPrefix}] mentions prefetch failed, client will refetch:`, message);
  }
}
