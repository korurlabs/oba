"use client";

import { useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { AlertCircle, Loader2, MessageCircle, Search, SquarePen } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { UserAvatar, UserAvatarStack } from "@/components/ui/user-avatar";
import { useChatDirectConversations, useChatDirectUnread } from "../../hooks/use-chat-direct";
import { useChatMeId } from "../../hooks/use-chat-messages";
import { chatSystemText, chatUserName } from "../../lib/chat-direct";
import { chatDirectPanel } from "../../lib/chat-direct-panel";
import { chatMessagePlainText } from "../../lib/chat-message-text";
import { ChatDirectKind, type ChatDirectConversationResponse } from "../../schemas";
import { ChatDirectHeader } from "./chat-direct-header";
import { useChatDirectDisplay } from "./use-direct-display";

/**
 * The reader's direct messages and group chats, most recent first: who, the
 * newest message ("You: …" for the reader's own, the sender's name in a
 * group), when, and how many are unread. A search narrows them by title.
 */
export function ChatDirectInbox({ onClose }: { onClose: () => void }) {
  const t = useTranslations("chat.direct");
  const meId = useChatMeId();
  const { data: conversations, isPending, isError, error, refetch, isFetching } = useChatDirectConversations();
  const unread = useChatDirectUnread();
  const display = useChatDirectDisplay(meId);
  const [search, setSearch] = useState("");

  const needle = search.trim().toLowerCase();
  const shown = useMemo(
    () =>
      (conversations ?? []).filter(
        (conversation) => !needle || display.title(conversation).toLowerCase().includes(needle),
      ),
    [conversations, needle, display],
  );

  let body;
  if (isPending) {
    body = (
      <div className="text-muted-foreground flex flex-1 items-center justify-center gap-2 text-xs">
        <Loader2 className="h-4 w-4 animate-spin" />
        {t("loading")}
      </div>
    );
  } else if (isError && !conversations) {
    body = (
      <div role="alert" className="flex flex-1 flex-col items-center justify-center gap-2 p-6 text-center">
        <AlertCircle className="text-destructive h-6 w-6" />
        <p className="text-foreground text-sm font-medium">{t("loadError")}</p>
        {error?.message && <p className="text-muted-foreground text-xs">{error.message}</p>}
        <Button variant="outline" size="sm" disabled={isFetching} onClick={() => void refetch()}>
          {t("retry")}
        </Button>
      </div>
    );
  } else if ((conversations ?? []).length === 0) {
    body = (
      <div className="flex flex-1 flex-col items-center justify-center gap-3 p-6 text-center">
        <MessageCircle className="text-muted-foreground h-8 w-8" aria-hidden />
        <div>
          <p className="text-foreground text-sm font-medium">{t("emptyTitle")}</p>
          <p className="text-muted-foreground mt-1 text-xs">{t("emptyDescription")}</p>
        </div>
        <Button size="sm" onClick={() => chatDirectPanel.show({ kind: "new" })}>
          <SquarePen />
          {t("newMessage")}
        </Button>
      </div>
    );
  } else {
    body = (
      <ul className="flex-1 overflow-y-auto" aria-label={t("listLabel")}>
        {shown.length === 0 && <li className="text-muted-foreground p-6 text-center text-xs">{t("noMatch")}</li>}
        {shown.map((conversation) => (
          <InboxRow
            key={conversation.id}
            conversation={conversation}
            title={display.title(conversation)}
            avatars={display.avatars(conversation)}
            unread={unread.byId.get(conversation.id) ?? 0}
            meId={meId}
          />
        ))}
      </ul>
    );
  }

  return (
    <>
      <ChatDirectHeader
        title={t("title")}
        onClose={onClose}
        actions={
          <Button
            variant="ghost"
            size="icon-sm"
            onClick={() => chatDirectPanel.show({ kind: "new" })}
            aria-label={t("newMessage")}
            title={t("newMessage")}
          >
            <SquarePen />
          </Button>
        }
      />
      {(conversations ?? []).length > 0 && (
        <div className="border-border relative border-b px-3 py-2">
          <Search className="text-muted-foreground absolute top-1/2 left-5 h-4 w-4 -translate-y-1/2" aria-hidden />
          <Input
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            placeholder={t("search")}
            aria-label={t("search")}
            className="h-8 pl-8 text-sm"
          />
        </div>
      )}
      {body}
    </>
  );
}

function InboxRow({
  conversation,
  title,
  avatars,
  unread,
  meId,
}: {
  conversation: ChatDirectConversationResponse;
  title: string;
  avatars: ReturnType<ReturnType<typeof useChatDirectDisplay>["avatars"]>;
  unread: number;
  meId: string | undefined;
}) {
  const t = useTranslations("chat.direct");
  const tMessage = useTranslations("chat.message");
  const tSystem = useTranslations("chat.system");
  const dates = useDateFormat();
  const group = conversation.kind === ChatDirectKind.GROUP;
  const last = conversation.lastMessage;

  const preview = (() => {
    if (!last) return t("noMessagesYet");
    const system = chatSystemText(last, meId, tMessage("unknownMember"), tSystem("you"));
    if (system) return tSystem(system.key, system.values);
    const text = chatMessagePlainText(last, tMessage("unknownMember")) || t("attachment");
    if (last.author?.userId === meId) return t("previewMine", { text });
    if (group) return t("previewFrom", { name: chatUserName(last.author ?? undefined) || t("unknownMember"), text });
    return text;
  })();
  const when = (() => {
    const day = dates.relativeDay(dates.dayKey(conversation.lastActivityAt));
    return day === "today" ? dates.formatTime(conversation.lastActivityAt) : dates.formatDate(conversation.lastActivityAt);
  })();

  return (
    <li>
      <button
        type="button"
        onClick={() => chatDirectPanel.show({ kind: "conversation", id: conversation.id })}
        className="hover:bg-muted/60 focus-visible:bg-muted/60 flex w-full items-center gap-3 px-3 py-2.5 text-left outline-none"
        aria-label={unread > 0 ? t("rowUnread", { title, count: unread }) : title}
      >
        <span className="flex w-9 shrink-0 justify-center">
          {group ? (
            <UserAvatarStack users={avatars} max={2} total={avatars.length} size="sm" />
          ) : (
            <UserAvatar user={avatars[0] ?? {}} size="md" showName={false} />
          )}
        </span>
        <span className="min-w-0 flex-1">
          <span className="flex items-baseline gap-2">
            <span className={cn("text-foreground min-w-0 flex-1 truncate text-sm", unread > 0 && "font-semibold")}>
              {title}
            </span>
            <span className="text-muted-foreground shrink-0 text-[11px]" suppressHydrationWarning>
              {when}
            </span>
          </span>
          <span className="flex items-center gap-2">
            <span
              className={cn(
                "min-w-0 flex-1 truncate text-xs",
                unread > 0 ? "text-foreground" : "text-muted-foreground",
              )}
            >
              {preview}
            </span>
            {unread > 0 && (
              <span className="bg-primary text-primary-foreground flex h-[18px] min-w-[18px] shrink-0 items-center justify-center rounded-full px-1 text-[10px] font-semibold tabular-nums">
                {unread > 99 ? "99+" : unread}
              </span>
            )}
          </span>
        </span>
      </button>
    </li>
  );
}
