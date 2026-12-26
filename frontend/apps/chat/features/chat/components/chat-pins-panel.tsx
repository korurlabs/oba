"use client";

import { useTranslations } from "next-intl";
import { AlertCircle, Pin } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import { useChatOpenChannelId } from "../hooks/use-chat-channels";
import { useChatPins } from "../hooks/use-chat-messages";
import type { ChatMessageResponse } from "../schemas";
import { ChatPanelStatus } from "./chat-panel-status";
import { ChatFoundMessage, ChatLoadMore } from "./chat-search-panel";

/**
 * The pinned messages of the channel and its threads, most recently pinned
 * first, each with Jump. A pin or unpin anywhere refreshes the list through
 * the PIN_CHANGED signal.
 */
export function ChatPinsPanel({
  onJump,
}: {
  /** Shows the message: in the channel around it, or in its thread's panel. */
  onJump: (message: ChatMessageResponse) => void;
}) {
  const t = useTranslations("chat.pins");
  const channelId = useChatOpenChannelId();
  const {
    data,
    error,
    isPending,
    isError,
    isFetching,
    refetch,
    fetchNextPage,
    hasNextPage,
    isFetchingNextPage,
    isFetchNextPageError,
  } = useChatPins(channelId);

  const messages = data?.pages.flatMap((page) => page.items) ?? [];

  return (
    <>
      <ChatPanelStatus
        loading={isPending ? t("loading") : null}
        shown={messages.length > 0 ? t("shown", { count: messages.length }) : null}
      >
        {data && (
          <div className="flex flex-col items-center gap-2 py-8">
            <Pin className="h-5 w-5" aria-hidden />
            <p className="text-chat-foreground font-medium">{t("emptyTitle")}</p>
            <p>{t("emptyDescription")}</p>
          </div>
        )}
      </ChatPanelStatus>
      {isError && !data && (
        <div role="alert" className="flex flex-col items-center gap-2 py-6 text-center">
          <AlertCircle className="text-destructive h-5 w-5" />
          <p className="text-foreground text-xs font-medium">{t("loadError")}</p>
          {error?.message && <p className="text-muted-foreground text-xs">{error.message}</p>}
          <Button variant="outline" size="sm" className="h-7" disabled={isFetching} onClick={() => void refetch()}>
            {t("retry")}
          </Button>
        </div>
      )}
      {messages.length > 0 && (
        <div className="flex flex-col gap-1">
          <ul className="flex flex-col" aria-label={t("title")}>
            {messages.map((message) => (
              <li key={message.id}>
                <ChatFoundMessage message={message} onJump={onJump} />
              </li>
            ))}
          </ul>
          <ChatLoadMore
            hasNextPage={hasNextPage}
            isFetchingNextPage={isFetchingNextPage}
            isFetchNextPageError={isFetchNextPageError}
            fetchNextPage={fetchNextPage}
            labels={{ loadMore: t("loadMore"), loadMoreError: t("loadMoreError"), retry: t("retry") }}
          />
        </div>
      )}
    </>
  );
}
