import { useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";

import { applyChatReadReceiptSignal } from "@/components/chat/chatReadReceiptModel";
import { getChatReadReceipts } from "@/hooks/queries/chatApi";
import { chatKeys } from "@/hooks/queries/chatCache";
import { chatChannelReadReceiptsDestination } from "@/hooks/queries/chatRealtime";
import { useRealtimeResync, useRealtimeSubscription } from "@/lib/realtime";
import { useActiveOrganizationId } from "@/lib/organizationStore";
import { chatReadReceiptSignalSchema, type ChatReadReceiptsResponse } from "@/lib/schemas/chat";

const LOG_PREFIX = "[chat-read-receipts]";

/**
 * The read positions of every reader of one conversation (the channel, or
 * one of its threads), from which each message's ticks and "Read by" list are
 * worked out: one request when the conversation opens, however many messages
 * it shows.
 *
 * With `live` it also follows the channel's read receipt topic: a READ_RECEIPT
 * moves the reader forward in the cache, and one of a reader the cache does
 * not hold (someone who joined since) refetches, since only the server knows
 * when they joined. An unreadable frame and every reconnect refetch too. The
 * screen of the conversation is live; the message actions sheet over it only
 * reads the same cache.
 */
export function useChatReadReceipts(
  channelId: string | null,
  threadId: string | null,
  live: boolean = true
) {
  const queryClient: QueryClient = useQueryClient();
  const orgId: string | null = useActiveOrganizationId();
  const queryKey = chatKeys.readReceipts(orgId ?? "", channelId ?? "", threadId);

  const query = useQuery<ChatReadReceiptsResponse>({
    queryKey,
    queryFn: () => getChatReadReceipts(channelId as string, threadId),
    enabled: !!orgId && !!channelId,
  });

  useRealtimeSubscription(
    live && orgId && channelId ? chatChannelReadReceiptsDestination(orgId, channelId) : null,
    (body: unknown) => {
      const parsed = chatReadReceiptSignalSchema.safeParse(body);
      if (!parsed.success) {
        console.error(`${LOG_PREFIX} unreadable signal; refetching`, parsed.error);
        void queryClient.invalidateQueries({ queryKey });
        return;
      }
      const signal = parsed.data;
      if (signal.channelId !== channelId || signal.threadId !== threadId) return;
      const cached: ChatReadReceiptsResponse | undefined =
        queryClient.getQueryData<ChatReadReceiptsResponse>(queryKey);
      if (!cached) return;
      const next = applyChatReadReceiptSignal(cached, signal);
      if (next === "refetch") void queryClient.invalidateQueries({ queryKey });
      else if (next !== cached) queryClient.setQueryData(queryKey, next);
    }
  );

  useRealtimeResync(() => {
    if (live && orgId && channelId) void queryClient.invalidateQueries({ queryKey });
  });

  return query;
}
