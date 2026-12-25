"use client";

import { useCallback } from "react";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { useChatParams } from "../../hooks/use-chat-params";
import { CHATS_PATH } from "../../lib/chat-route";
import { ChatDirectConversation } from "./chat-direct-conversation";

/**
 * The page of one conversation of the private space, filling the page beside
 * the menu. `?jump=<messageId>` shows that message and is taken out of the URL
 * once it is shown, so the same search result can be opened again. Closing
 * the conversation goes back to the channels.
 */
export function ChatDirectRoute({ channelId }: { channelId: string }) {
  const router = useRouter();
  const [{ jump }, setParams] = useChatParams();
  const onJumpConsumed = useCallback(() => void setParams({ jump: null }), [setParams]);
  return (
    <div className="flex h-full flex-col">
      <ChatDirectConversation
        key={channelId}
        channelId={channelId}
        jumpTo={jump}
        onJumpConsumed={onJumpConsumed}
        onBack={null}
        onClose={() => router.push(CHATS_PATH)}
      />
    </div>
  );
}
