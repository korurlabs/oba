"use client";

import { useTranslations } from "next-intl";
import { Plus } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@oba/ui/sky/button";
import { Skeleton } from "@/components/ui/skeleton";
import { UserAvatar, UserAvatarStack } from "@/components/ui/user-avatar";
import { useChatDirectConversations, useChatDirectUnread } from "../hooks/use-chat-direct";
import { useChatMeId } from "../hooks/use-chat-messages";
import { chatDirectPanel } from "../lib/chat-direct-panel";
import { chatDirectPath } from "../lib/chat-space";
import { ChatDirectKind } from "../schemas";
import { HoverPrefetchLink } from "@/components/layout/hover-prefetch-link";
import { useChatDirectDisplay } from "./direct/use-direct-display";

/**
 * The channel column of the private space: the reader's direct messages and
 * group chats, most recent first, each opening its own page. A new
 * conversation starts in the direct message panel, which holds the people
 * picker.
 */
export function ChatPrivateSpace({ activePath, onNavigate }: { activePath: string; onNavigate: () => void }) {
  const t = useTranslations("chat.direct");
  const tSpaces = useTranslations("chat.spaces");
  const meId = useChatMeId();
  const display = useChatDirectDisplay(meId);
  const { data: conversations, isPending, isError, refetch, isFetching } = useChatDirectConversations();
  const { byId } = useChatDirectUnread();

  let list;
  if (isPending) {
    list = <Skeleton className="m-2 h-8" />;
  } else if (isError) {
    list = (
      <p className="text-muted-foreground flex items-center gap-2 px-2 py-2 text-xs">
        {t("loadError")}
        <button type="button" className="text-foreground underline-offset-2 hover:underline" disabled={isFetching} onClick={() => void refetch()}>
          {t("retry")}
        </button>
      </p>
    );
  } else if (conversations.length === 0) {
    list = <p className="text-muted-foreground px-2 py-2 text-xs">{t("emptyDescription")}</p>;
  } else {
    list = (
      <ul aria-label={t("listLabel")} className="flex flex-col gap-px py-2">
        {conversations.map((conversation) => {
          const href = chatDirectPath(conversation.id);
          const title = display.title(conversation);
          const avatars = display.avatars(conversation);
          const unread = byId.get(conversation.id) ?? 0;
          const active = activePath === href;
          return (
            <li key={conversation.id}>
              <HoverPrefetchLink
                href={href}
                onClick={onNavigate}
                aria-current={active ? "page" : undefined}
                aria-label={unread > 0 ? t("rowUnread", { title, count: unread }) : title}
                className={cn(
                  "flex h-9 items-center gap-2 rounded-md px-2 text-sm",
                  active ? "bg-sidebar-accent text-foreground" : "text-muted-foreground hover:bg-sidebar-accent hover:text-foreground",
                  unread > 0 && "text-foreground font-semibold",
                )}
              >
                {conversation.kind === ChatDirectKind.GROUP ? (
                  <UserAvatarStack users={avatars} max={2} total={avatars.length} size="sm" />
                ) : (
                  <UserAvatar user={avatars[0] ?? {}} size="sm" showName={false} />
                )}
                <span className="min-w-0 flex-1 truncate">{title}</span>
                {unread > 0 && (
                  <span className="bg-destructive text-destructive-foreground flex h-4 min-w-4 items-center justify-center rounded-sm px-1 font-mono text-[10px] tabular-nums">
                    {unread > 99 ? "99+" : unread}
                  </span>
                )}
              </HoverPrefetchLink>
            </li>
          );
        })}
      </ul>
    );
  }

  return (
    <>
      <div className="border-border flex h-12 items-center gap-2 border-b border-dashed px-2">
        <span className="text-foreground min-w-0 flex-1 truncate text-sm font-semibold">{tSpaces("private")}</span>
        <Button
          variant="ghost"
          size="icon-sm"
          aria-label={t("newMessage")}
          title={t("newMessage")}
          onClick={() => chatDirectPanel.show({ kind: "new" })}
        >
          <Plus />
        </Button>
      </div>
      {list}
    </>
  );
}
