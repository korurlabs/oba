"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useRealtimeResync } from "@/features/realtime/hooks/use-realtime-resync";
import { useRealtimeSubscription } from "@/features/realtime/hooks/use-realtime-subscription";
import { getChatReadReceipts, requireChatData } from "../api";
import { applyChatReadReceiptSignal } from "../lib/chat-read-receipts";
import { chatChannelReadReceiptsDestination } from "../lib/chat-realtime";
import { chatReadReceiptSignalSchema, type ChatReadReceiptsResponse } from "../schemas";
import { CHAT_KEYS } from "./query-keys";
import { useChatOrganizationId } from "./use-chat-messages";

const LOG_PREFIX = "[chat-read-receipts]";

/**
 * The read positions of every reader of one conversation (the channel, or one
 * of its threads), from which each message's ticks and "Read by" list are
 * worked out: one request when the conversation opens, however many messages
 * it shows.
 *
 * READ_RECEIPT signals on the channel's read receipt topic move readers
 * forward in the cache. A signal of a reader the cache does not hold (someone
 * who joined since) refetches, since only the server knows when they joined.
 * An unreadable frame and every reconnect refetch too, since signals of the
 * gap are lost. The channel view and a thread panel of the same channel share
 * one subscription; each applies the signals of its own conversation.
 */
export function useChatReadReceipts(channelId: string | null, threadId: string | null) {
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  const queryKey = CHAT_KEYS.readReceipts(orgId ?? "", channelId ?? "", threadId);

  const query = useQuery({
    queryKey,
    queryFn: async () => requireChatData(await getChatReadReceipts(channelId!, threadId)),
    enabled: !!orgId && !!channelId,
  });

  useRealtimeSubscription(
    orgId && channelId ? chatChannelReadReceiptsDestination(orgId, channelId) : null,
    (body: unknown) => {
      const parsed = chatReadReceiptSignalSchema.safeParse(body);
      if (!parsed.success) {
        console.error(`${LOG_PREFIX} unreadable signal; refetching`, parsed.error);
        void queryClient.invalidateQueries({ queryKey });
        return;
      }
      const signal = parsed.data;
      if (signal.channelId !== channelId || signal.threadId !== threadId) return;
      const cached = queryClient.getQueryData<ChatReadReceiptsResponse>(queryKey);
      if (!cached) return;
      const next = applyChatReadReceiptSignal(cached, signal);
      if (next === "refetch") void queryClient.invalidateQueries({ queryKey });
      else if (next !== cached) queryClient.setQueryData(queryKey, next);
    },
  );

  useRealtimeResync(() => {
    if (orgId && channelId) void queryClient.invalidateQueries({ queryKey });
  });

  return query;
}
