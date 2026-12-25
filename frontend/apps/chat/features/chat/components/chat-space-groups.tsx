"use client";

import { useTranslations } from "next-intl";
import { ChevronRight, Hash, Pencil, Volume2 } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Badge } from "@oba/ui/sky/badge";
import { HoverPrefetchLink } from "@/components/layout/hover-prefetch-link";
import { VoiceParticipantList } from "@/features/voice/components/voice-participant-list";
import { useVoiceSession } from "@/features/voice/components/voice-session-provider";
import { useChatOpenChannelId } from "../hooks/use-chat-channels";
import { useChatCollapsedSpaceGroups } from "../hooks/use-chat-spaces";
import { chatChannelUnreadById, useChatUnread } from "../hooks/use-mark-read";
import { chatChannelPath } from "../lib/chat-route";
import { chatSpaceSections } from "../lib/chat-space";
import {
  CHAT_UNREAD_CAP,
  ChatChannelType,
  type ChatChannelResponse,
  type ChatConversationUnreadResponse,
  type ChatSpaceGroup,
  type ChatSpaceResponse,
} from "../schemas";

/**
 * A space's channels in the shared order the admins set: the ungrouped ones
 * on top, then each space group, which the reader opens and closes (the
 * choice follows them to every device). A closed group still shows its open
 * channel. A voice channel lists who is in its call under it and joins the
 * call on a click. OWNER and ADMIN rename or delete a group from its heading.
 */
export function ChatSpaceGroups({
  space,
  channels,
  onNavigate,
  onEditGroup,
}: {
  space: ChatSpaceResponse;
  channels: readonly ChatChannelResponse[];
  onNavigate: () => void;
  onEditGroup?: (group: ChatSpaceGroup) => void;
}) {
  const t = useTranslations("chat.spaces");
  const { collapsed, toggle } = useChatCollapsedSpaceGroups();
  const { data: unread } = useChatUnread();
  const unreadById = chatChannelUnreadById(unread);
  const activeId = useChatOpenChannelId();
  const { channel: voiceChannel } = useVoiceSession();
  const sections = chatSpaceSections(space, channels);

  if (sections.every((section) => section.channels.length === 0 && !section.group)) {
    return <p className="text-muted-foreground px-2 py-2 text-xs">{t("empty")}</p>;
  }

  const rows = (list: ChatChannelResponse[]) =>
    list.map((channel) => (
      <ChannelRow
        key={channel.id}
        channel={channel}
        active={channel.id === activeId || channel.id === voiceChannel?.id}
        unread={unreadById.get(channel.id)}
        onNavigate={onNavigate}
      />
    ));

  return (
    <div aria-label={t("channelsLabel", { name: space.name })} role="group" className="flex flex-col gap-3 py-2">
      {sections.map(({ group, channels: list }) => {
        if (!group) return list.length > 0 ? <ul key="top" className="flex flex-col gap-px">{rows(list)}</ul> : null;
        const open = !collapsed.has(group.id);
        const shown = open ? list : list.filter((channel) => channel.id === activeId);
        return (
          <section key={group.id}>
            <div className="group/heading flex items-center">
              <button
                type="button"
                aria-expanded={open}
                onClick={() => void toggle(group.id)}
                className="text-muted-foreground hover:text-foreground flex min-w-0 flex-1 items-center gap-1 px-1 py-0.5 text-[11px] font-semibold tracking-wide uppercase"
              >
                <ChevronRight className={cn("size-3 shrink-0 transition-transform", open && "rotate-90")} />
                <span className="truncate">{group.name}</span>
              </button>
              {onEditGroup && (
                <button
                  type="button"
                  aria-label={t("changeGroup", { name: group.name })}
                  onClick={() => onEditGroup(group)}
                  className="text-muted-foreground hover:text-foreground flex size-5 shrink-0 items-center justify-center opacity-0 group-hover/heading:opacity-100 focus-visible:opacity-100 pointer-coarse:opacity-100"
                >
                  <Pencil className="size-3" />
                </button>
              )}
            </div>
            {shown.length > 0 && <ul className="mt-0.5 flex flex-col gap-px">{rows(shown)}</ul>}
          </section>
        );
      })}
    </div>
  );
}

function ChannelRow({
  channel,
  active,
  unread,
  onNavigate,
}: {
  channel: ChatChannelResponse;
  active: boolean;
  unread: ChatConversationUnreadResponse | undefined;
  onNavigate: () => void;
}) {
  const t = useTranslations("chat.channels");
  const { join } = useVoiceSession();
  const voice = channel.type === ChatChannelType.VOICE;
  const Icon = voice ? Volume2 : Hash;
  const count = unread?.unread ?? 0;
  const mentions = unread?.mentionCount ?? 0;
  const shown = count >= CHAT_UNREAD_CAP ? `${CHAT_UNREAD_CAP - 1}+` : String(count);
  let countLabel: string | undefined;
  if (mentions > 0) countLabel = t("unreadMentions", { count: shown, mentions });
  else if (count > 0) countLabel = t("unread", { count: shown });

  const rowClass = cn(
    "flex h-8 items-center gap-2 rounded-md px-2 text-sm",
    active ? "bg-sidebar-accent text-foreground font-medium" : "text-muted-foreground hover:bg-sidebar-accent hover:text-foreground",
    count > 0 && !active && "text-foreground font-semibold",
  );
  const content = (
    <>
      <Icon className="size-4 shrink-0" />
      <span className="min-w-0 flex-1 truncate">
        {channel.name}
        {countLabel && <span className="sr-only">, {countLabel}</span>}
      </span>
      {count > 0 && (
        <Badge
          aria-hidden
          variant={mentions > 0 ? "destructive" : "secondary"}
          className="h-4 min-w-4 shrink-0 justify-center px-1 py-0 font-mono text-[10px] tabular-nums"
        >
          {shown}
        </Badge>
      )}
    </>
  );

  return (
    <li>
      {channel.member ? (
        <HoverPrefetchLink
          href={chatChannelPath(channel)}
          aria-current={active ? "page" : undefined}
          title={voice ? t("joinVoice", { name: channel.name }) : undefined}
          className={rowClass}
          onClick={() => {
            if (voice) join(channel);
            onNavigate();
          }}
        >
          {content}
        </HoverPrefetchLink>
      ) : (
        // OWNER and ADMIN see the channels of every space; the channel pages still open only those they are on.
        <span className={cn(rowClass, "opacity-60")} title={t("notMember")}>
          {content}
        </span>
      )}
      {voice && channel.member && (
        <VoiceParticipantList channelId={channel.id} channelName={channel.name} className="pl-6" />
      )}
    </li>
  );
}
