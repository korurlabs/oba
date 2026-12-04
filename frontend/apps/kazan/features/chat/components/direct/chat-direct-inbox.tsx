"use client";

import { useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { AlertCircle, Loader2, MessageCircle, Pin, PinOff, Search, SquarePen } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { UserAvatar, UserAvatarStack } from "@/components/ui/user-avatar";
import { useDebounce } from "@oba/shared/hooks/use-debounce";
import { hasKazanAccess } from "@/lib/kazan-member-access";
import {
  useChatDirectConversations,
  useChatDirectSearch,
  useChatDirectUnread,
  useOpenChatDirect,
} from "../../hooks/use-chat-direct";
import { useChatMeId, useChatMembers } from "../../hooks/use-chat-messages";
import { chatSystemText, chatUserName } from "../../lib/chat-direct";
import { chatDirectPanel, useChatDirectPanel } from "../../lib/chat-direct-panel";
import { chatMessagePlainText } from "../../lib/chat-message-text";
import {
  CHAT_SEARCH_MIN,
  ChatDirectKind,
  type ChatDirectConversationResponse,
  type ChatMemberResponse,
  type ChatMessageResponse,
} from "../../schemas";
import { memberDisplayName } from "../chat-channel-dialog";
import { ChatDirectHeader } from "./chat-direct-header";
import { useChatDirectDisplay } from "./use-direct-display";
import { ChatUserAvatar } from "../chat-user-avatar";

/**
 * The reader's direct messages and group chats, most recent first: who, the
 * newest message ("You: …" for the reader's own, the sender's name in a
 * group), when, and how many are unread.
 *
 * The search finds, as one types, the conversations by title, the people of
 * the organization by name or email (a click opens the direct message with
 * them, the existing one or a new one, without going through New message),
 * and the messages of the reader's own conversations, as WhatsApp does: a
 * click opens the conversation at that message.
 */
export function ChatDirectInbox({ onClose }: { onClose: () => void }) {
  const t = useTranslations("chat.direct");
  const meId = useChatMeId();
  const { data: conversations, isPending, isError, error, refetch, isFetching } = useChatDirectConversations();
  const unread = useChatDirectUnread();
  const display = useChatDirectDisplay(meId);
  const { pinned } = useChatDirectPanel();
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
  } else if (needle) {
    body = (
      <InboxSearchResults
        needle={needle}
        conversations={shown}
        allConversations={conversations ?? []}
        display={display}
        unread={unread.byId}
        meId={meId}
      />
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
          <>
            <Button
              variant="ghost"
              size="icon-sm"
              onClick={() => chatDirectPanel.show({ kind: "new" })}
              aria-label={t("newMessage")}
              title={t("newMessage")}
            >
              <SquarePen />
            </Button>
            <Button
              variant="ghost"
              size="icon-sm"
              onClick={() => chatDirectPanel.setPinned(!pinned)}
              aria-pressed={pinned}
              aria-label={pinned ? t("unpin") : t("pin")}
              title={pinned ? t("unpin") : t("pin")}
            >
              {pinned ? <PinOff /> : <Pin />}
            </Button>
          </>
        }
      />
      {!isPending && !(isError && !conversations) && (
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
    if (group)
      return t("previewFrom", {
        name: chatUserName(last.author ?? undefined) || t("unknownMember"),
        text,
      });
    return text;
  })();
  const when = (() => {
    const day = dates.relativeDay(dates.dayKey(conversation.lastActivityAt));
    return day === "today"
      ? dates.formatTime(conversation.lastActivityAt)
      : dates.formatDate(conversation.lastActivityAt);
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

/** How many people the search offers at most. */
const PEOPLE_LIMIT = 8;
/** How long typing settles before the messages are searched. */
const SEARCH_DEBOUNCE_MS = 250;

type Display = ReturnType<typeof useChatDirectDisplay>;

function InboxSearchResults({
  needle,
  conversations,
  allConversations,
  display,
  unread,
  meId,
}: {
  needle: string;
  conversations: ChatDirectConversationResponse[];
  allConversations: ChatDirectConversationResponse[];
  display: Display;
  unread: ReadonlyMap<string, number>;
  meId: string | undefined;
}) {
  const t = useTranslations("chat.direct");
  const { data: members } = useChatMembers();
  const openDirect = useOpenChatDirect();
  const { debouncedValue: query } = useDebounce(needle, SEARCH_DEBOUNCE_MS);
  const messages = useChatDirectSearch(query);

  // People already shown as a matching one-to-one conversation are not listed twice.
  const shownPeople = useMemo(() => {
    const inShown = new Set(
      conversations
        .filter((conversation) => conversation.kind === ChatDirectKind.ONE_TO_ONE)
        .flatMap((conversation) => conversation.memberIds),
    );
    return (members ?? [])
      .filter(
        (member) =>
          member.userId !== meId &&
          !inShown.has(member.userId) &&
          member.role !== "GUEST" &&
          hasKazanAccess(member) &&
          (memberDisplayName(member).toLowerCase().includes(needle) ||
            (member.email ?? "").toLowerCase().includes(needle)),
      )
      .slice(0, PEOPLE_LIMIT);
  }, [members, conversations, needle, meId]);

  const byId = useMemo(() => new Map(allConversations.map((c) => [c.id, c])), [allConversations]);
  const searching = needle.length >= CHAT_SEARCH_MIN;
  const found = messages.data ?? [];
  const nothing =
    conversations.length === 0 &&
    shownPeople.length === 0 &&
    (!searching || (!messages.isFetching && query === needle && found.length === 0));

  const open = (member: ChatMemberResponse) =>
    openDirect.mutate(member.userId, {
      onSuccess: (conversation) => chatDirectPanel.show({ kind: "conversation", id: conversation.id }),
    });

  return (
    <div className="flex-1 overflow-y-auto" aria-live="polite">
      {nothing && <p className="text-muted-foreground p-6 text-center text-xs">{t("noMatch")}</p>}
      {conversations.length > 0 && (
        <Section label={t("sectionConversations")}>
          {conversations.map((conversation) => (
            <InboxRow
              key={conversation.id}
              conversation={conversation}
              title={display.title(conversation)}
              avatars={display.avatars(conversation)}
              unread={unread.get(conversation.id) ?? 0}
              meId={meId}
            />
          ))}
        </Section>
      )}
      {shownPeople.length > 0 && (
        <Section label={t("sectionPeople")}>
          {shownPeople.map((member) => {
            const name = memberDisplayName(member);
            return (
              <li key={member.userId}>
                <button
                  type="button"
                  onClick={() => open(member)}
                  disabled={openDirect.isPending}
                  className="hover:bg-muted/60 focus-visible:bg-muted/60 flex w-full items-center gap-3 px-3 py-2 text-left outline-none disabled:opacity-60"
                  aria-label={t("messagePerson", { name })}
                >
                  <span className="flex w-9 shrink-0 justify-center">
                    <UserAvatar
                      user={{
                        firstName: member.firstName ?? undefined,
                        lastName: member.lastName ?? undefined,
                        email: member.email ?? undefined,
                      }}
                      online={member.online}
                      size="md"
                      showName={false}
                    />
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="text-foreground block truncate text-sm">{name}</span>
                    {member.email && (
                      <span className="text-muted-foreground block truncate text-xs">{member.email}</span>
                    )}
                  </span>
                </button>
              </li>
            );
          })}
        </Section>
      )}
      {searching && (
        <Section label={t("sectionMessages")}>
          {(messages.isFetching || query !== needle) && found.length === 0 ? (
            <li className="text-muted-foreground flex items-center gap-2 px-3 py-2 text-xs">
              <Loader2 className="h-3.5 w-3.5 animate-spin" />
              {t("searching")}
            </li>
          ) : messages.isError ? (
            <li className="text-destructive px-3 py-2 text-xs">{t("searchError")}</li>
          ) : found.length === 0 ? (
            <li className="text-muted-foreground px-3 py-2 text-xs">{t("noMessageMatch")}</li>
          ) : (
            found.map((message) => (
              <MessageResult
                key={message.id}
                message={message}
                conversation={byId.get(message.channelId)}
                display={display}
                needle={query}
                meId={meId}
              />
            ))
          )}
        </Section>
      )}
    </div>
  );
}

function Section({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <section>
      <h3 className="text-muted-foreground px-3 pt-3 pb-1 text-[11px] font-semibold tracking-wide uppercase">
        {label}
      </h3>
      <ul aria-label={label}>{children}</ul>
    </section>
  );
}

/** The text around the first match, with the match marked. */
function Snippet({ text, needle }: { text: string; needle: string }) {
  const at = text.toLowerCase().indexOf(needle);
  if (at < 0 || !needle) return <>{text}</>;
  const start = Math.max(0, at - 24);
  return (
    <>
      {start > 0 && "…"}
      {text.slice(start, at)}
      <mark className="bg-primary/25 text-foreground rounded-sm">{text.slice(at, at + needle.length)}</mark>
      {text.slice(at + needle.length)}
    </>
  );
}

function MessageResult({
  message,
  conversation,
  display,
  needle,
  meId,
}: {
  message: ChatMessageResponse;
  conversation: ChatDirectConversationResponse | undefined;
  display: Display;
  needle: string;
  meId: string | undefined;
}) {
  const t = useTranslations("chat.direct");
  const tMessage = useTranslations("chat.message");
  const dates = useDateFormat();
  const title = conversation ? display.title(conversation) : t("title");
  const author =
    message.author?.userId === meId ? t("you") : chatUserName(message.author ?? undefined) || t("unknownMember");
  const text = chatMessagePlainText(message, tMessage("unknownMember"));
  const day = dates.relativeDay(dates.dayKey(message.createdAt));
  const when = day === "today" ? dates.formatTime(message.createdAt) : dates.formatDate(message.createdAt);

  return (
    <li>
      <button
        type="button"
        onClick={() =>
          chatDirectPanel.show({
            kind: "conversation",
            id: message.channelId,
            messageId: message.id,
          })
        }
        className="hover:bg-muted/60 focus-visible:bg-muted/60 flex w-full items-start gap-3 px-3 py-2 text-left outline-none"
        aria-label={t("openMessage", { title })}
      >
        <span className="flex w-9 shrink-0 justify-center pt-0.5">
          <ChatUserAvatar
            userId={message.author?.userId}
            user={{
              firstName: message.author?.firstName ?? undefined,
              lastName: message.author?.lastName ?? undefined,
              email: message.author?.email,
            }}
            size="sm"
            showName={false}
          />
        </span>
        <span className="min-w-0 flex-1">
          <span className="flex items-baseline gap-2">
            <span className="text-foreground min-w-0 flex-1 truncate text-sm">{title}</span>
            <span className="text-muted-foreground shrink-0 text-[11px]" suppressHydrationWarning>
              {when}
            </span>
          </span>
          <span className="text-muted-foreground line-clamp-2 text-xs">
            <span className="text-foreground/80">{author}: </span>
            <Snippet text={text} needle={needle} />
          </span>
        </span>
      </button>
    </li>
  );
}
