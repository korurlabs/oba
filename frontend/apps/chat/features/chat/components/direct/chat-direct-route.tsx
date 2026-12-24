"use client";

import { useSearchParams } from "next/navigation";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { CHATS_PATH } from "../../lib/chat-route";
import { ChatDirectConversation } from "./chat-direct-conversation";

/**
 * The page of one conversation of the private space: the same conversation
 * as in the panel, filling the page. `?jump=<messageId>` opens it at that
 * message. Closing it goes back to the channels.
 */
export function ChatDirectRoute({ channelId }: { channelId: string }) {
  const router = useRouter();
  const jumpTo = useSearchParams().get("jump");
  return (
    <div className="bg-card flex min-h-0 flex-1 flex-col">
      <ChatDirectConversation
        key={channelId}
        channelId={channelId}
        jumpTo={jumpTo}
        onBack={null}
        onClose={() => router.push(CHATS_PATH)}
      />
    </div>
  );
}
