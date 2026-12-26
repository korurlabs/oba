"use client";

import { useTranslations } from "next-intl";
import { Plus, Search, SquarePen } from "lucide-react";
import { DropdownMenuItem } from "@oba/ui/sky/dropdown-menu";
import { cn } from "@oba/ui/lib/utils";
import { Skeleton } from "@/components/ui/skeleton";
import { UserAvatar, UserAvatarStack } from "@/components/ui/user-avatar";
import { useChatDirectConversations, useChatDirectUnread } from "../hooks/use-chat-direct";
import { useChatMeId } from "../hooks/use-chat-messages";
import { chatDirectPanel } from "../lib/chat-direct-panel";
import { chatDirectPath } from "../lib/chat-space";
import { ChatDirectKind } from "../schemas";
import { HoverPrefetchLink } from "@/components/layout/hover-prefetch-link";
import { chatPersonTone } from "../lib/chat-person-tone";
import { chatDirectOthers } from "../lib/chat-direct";
import { ChatColumnHeader } from "./chat-column-header";
import { ChatCornerBrackets } from "./chat-corner-brackets";
import { ChatCountBadge } from "./chat-count-badge";
import { useChatDirectDisplay } from "./direct/use-direct-display";

/**
 * The rows of the private space: the reader's direct messages and
 * group chats, most recent first, each opening its own page. A new
 * conversation starts in the direct message dialog, which holds the people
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
      <ul aria-label={t("listLabel")} className="flex flex-col">
        {conversations.map((conversation) => {
          const href = chatDirectPath(conversation.id);
          const title = display.title(conversation);
          const avatars = display.avatars(conversation);
          const unread = byId.get(conversation.id) ?? 0;
          const active = activePath === href;
          const [other] = chatDirectOthers(conversation, meId);
          return (
            <li key={conversation.id}>
              <HoverPrefetchLink
                href={href}
                onClick={onNavigate}
                aria-current={active ? "page" : undefined}
                aria-label={unread > 0 ? t("rowUnread", { title, count: unread }) : title}
                className={cn(
                  "relative flex h-[38px] items-center gap-2.5 rounded-[2px] px-2 text-[13.5px]",
                  active || unread > 0 ? "text-chat-strong font-semibold" : "text-chat-muted hover:text-chat-foreground",
                  active ? "bg-chat-active" : "hover:bg-chat-hover",
                )}
              >
                {active && <ChatCornerBrackets />}
                {conversation.kind === ChatDirectKind.GROUP ? (
                  <UserAvatarStack users={avatars} max={2} total={avatars.length} size="sm" />
                ) : (
                  <UserAvatar
                    user={avatars[0] ?? {}}
                    size="sm"
                    showName={false}
                    fallbackClassName={cn(other && chatPersonTone(other).avatar, "text-[9.5px]")}
                  />
                )}
                <span className="min-w-0 flex-1 truncate">{title}</span>
                {unread > 0 && !active && <ChatCountBadge count={unread} />}
              </HoverPrefetchLink>
            </li>
          );
        })}
      </ul>
    );
  }

  return (
    <>
      <div className="flex items-center gap-2 px-1.5 pt-3.5 pb-1.5">
        <span aria-hidden className="border-chat-blue size-[5px] border" />
        <h2 className="text-chat-label font-mono text-[9.5px] leading-3 font-normal tracking-[0.16em] uppercase">
          {tSpaces("directHeading")}
        </h2>
        <span aria-hidden className="bg-chat-border h-px flex-1" />
        <button
          type="button"
          aria-label={t("newMessage")}
          title={t("newMessage")}
          onClick={() => chatDirectPanel.show({ kind: "new" })}
          className="text-chat-label hover:text-chat-foreground relative cursor-pointer before:absolute before:-inset-1.5"
        >
          <Plus className="size-[13px]" />
        </button>
      </div>
      {list}
    </>
  );
}

/** The top of the private space's column: its name, how many messages are unread, and a menu to write and to search. */
export function ChatPrivateSpaceHeader() {
  const t = useTranslations("chat.spaces");
  const tDirect = useTranslations("chat.direct");
  const { total } = useChatDirectUnread();
  return (
    <ChatColumnHeader
      title={t("private")}
      meta={t("unread", { count: total })}
      menuLabel={t("menu", { name: t("private") })}
      menu={
        <>
          <DropdownMenuItem onSelect={() => chatDirectPanel.show({ kind: "new" })}>
            <SquarePen className="size-3.5" />
            {tDirect("newMessage")}
          </DropdownMenuItem>
          <DropdownMenuItem onSelect={() => chatDirectPanel.inbox()}>
            <Search className="size-3.5" />
            {tDirect("search")}
          </DropdownMenuItem>
        </>
      }
    />
  );
}
