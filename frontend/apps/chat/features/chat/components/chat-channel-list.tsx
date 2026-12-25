"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import {
  Hash,
  Lock,
  MoreHorizontal,
  Pencil,
  Plus,
  Volume2,
} from "lucide-react";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { HoverPrefetchLink } from "@/components/layout/hover-prefetch-link";
import {
  SidebarMenuSub,
  SidebarMenuSubButton,
  SidebarMenuSubItem,
  useSidebar,
} from "@oba/ui/sky/sidebar";
import { cn } from "@oba/ui/lib/utils";
import { Badge } from "@oba/ui/sky/badge";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import { Skeleton } from "@/components/ui/skeleton";
import { VoiceParticipantList } from "@/features/voice/components/voice-participant-list";
import { useVoiceSession } from "@/features/voice/components/voice-session-provider";
import { useChatChannelOrder } from "../hooks/use-chat-channel-order";
import { useChatOpenChannelId } from "../hooks/use-chat-channels";
import { useChatOrganizationId } from "../hooks/use-chat-messages";
import { chatChannelUnreadById, useChatUnread } from "../hooks/use-mark-read";
import { chatChannelPath } from "../lib/chat-route";
import {
  CHAT_UNREAD_CAP,
  ChatChannelType,
  ChatChannelVisibility,
  type ChatChannelResponse,
} from "../schemas";
import { ChatChannelDialog, useCanManageChatChannels } from "./chat-channel-dialog";

/**
 * The chat's GENERAL channels in the sidebar, in the order the reader
 * saved. The daily updates and pull requests channels are Kazan's and are not
 * listed here. Each row shows its unread count; a voice channel's row shows
 * who is in it instead and joins its call on a click. OWNER and ADMIN
 * also see the channels of spaces they do not read; such a row opens nothing,
 * because its content stays hidden from them.
 *
 * Renders a sub-list, so it goes inside the chat menu item, which opens and
 * closes it.
 */
export function ChatChannelList() {
  const orgId = useChatOrganizationId();
  // Keyed by organization: a dialog open in one organization never shows in another.
  return orgId ? <ChannelList key={orgId} /> : null;
}

function ChannelList() {
  const t = useTranslations("chat.channels");
  const router = useRouter();
  const { setOpenMobile } = useSidebar();
  const canManage = useCanManageChatChannels();
  const { channels, isPending, isError, refetch, isFetching } = useChatChannelOrder();
  const { data: unread } = useChatUnread();
  const unreadById = chatChannelUnreadById(unread);
  // The channel the chat's path names; none outside the chat.
  const activeId = useChatOpenChannelId();
  const { join: joinVoice, channel: voiceChannel } = useVoiceSession();
  const [createOpen, setCreateOpen] = useState(false);
  const [changeChannelId, setChangeChannelId] = useState<string | null>(null);
  const changeChannel = channels.find((channel) => channel.id === changeChannelId);

  let rows;
  if (isPending) {
    rows = (
      <>
        <Skeleton className="mx-2 my-1 h-5" />
        <Skeleton className="mx-2 my-1 h-5" />
      </>
    );
  } else if (isError) {
    rows = (
      <li className="flex items-center gap-1 px-2 py-1 text-xs">
        <span className="text-muted-foreground truncate">{t("loadError")}</span>
        <button
          type="button"
          className="text-foreground shrink-0 underline-offset-2 hover:underline disabled:opacity-50"
          disabled={isFetching}
          onClick={() => void refetch()}
        >
          {t("retry")}
        </button>
      </li>
    );
  } else if (channels.length === 0) {
    rows = <li className="text-muted-foreground px-2 py-1 text-xs">{t("empty")}</li>;
  } else {
    rows = channels.map((channel) => (
      <ChannelRow
        key={channel.id}
        channel={channel}
        active={channel.id === activeId || channel.id === voiceChannel?.id}
        unread={unreadById.get(channel.id)?.unread ?? 0}
        mentions={unreadById.get(channel.id)?.mentionCount ?? 0}
        onNavigate={() => setOpenMobile(false)}
        onJoin={() => joinVoice(channel)}
        onChange={canManage ? () => setChangeChannelId(channel.id) : undefined}
      />
    ));
  }

  return (
    <>
      <SidebarMenuSub aria-label={t("listLabel")} className="mr-px pr-0">
        {rows}
        {canManage && (
          <SidebarMenuSubItem>
            <SidebarMenuSubButton asChild size="sm" className="text-muted-foreground">
              <button type="button" onClick={() => setCreateOpen(true)}>
                <Plus />
                <span>{t("new")}</span>
              </button>
            </SidebarMenuSubButton>
          </SidebarMenuSubItem>
        )}
      </SidebarMenuSub>
      {canManage && (
        <>
          <ChatChannelDialog
            open={createOpen}
            onOpenChange={setCreateOpen}
            onCreated={(channel) => {
              setOpenMobile(false);
              router.push(chatChannelPath(channel));
            }}
          />
          <ChatChannelDialog
            open={!!changeChannel}
            onOpenChange={(open) => !open && setChangeChannelId(null)}
            channel={changeChannel}
          />
        </>
      )}
    </>
  );
}

interface ChannelRowProps {
  channel: ChatChannelResponse;
  active: boolean;
  unread: number;
  mentions: number;
  onNavigate: () => void;
  /** Joins the call of a voice channel. */
  onJoin: () => void;
  /** Opens the change dialog; undefined for a reader who may not change channels. */
  onChange?: () => void;
}

function ChannelRow({
  channel,
  active,
  unread,
  mentions,
  onNavigate,
  onJoin,
  onChange,
}: ChannelRowProps) {
  const t = useTranslations("chat.channels");
  const voice = channel.type === ChatChannelType.VOICE;
  const Icon = voice ? Volume2 : channel.visibility === ChatChannelVisibility.PRIVATE ? Lock : Hash;
  const shownUnread = unread >= CHAT_UNREAD_CAP ? `${CHAT_UNREAD_CAP - 1}+` : String(unread);
  const unreadLabel =
    unread === 0
      ? undefined
      : mentions > 0
        ? t("unreadMentions", { count: shownUnread, mentions })
        : t("unread", { count: shownUnread });

  const content = (
    <>
      <Icon />
      <span
        className={cn("min-w-0 flex-1 truncate", unread > 0 && "text-foreground font-semibold")}
      >
        {channel.name}
        {unreadLabel && <span className="sr-only">, {unreadLabel}</span>}
      </span>
      {unread > 0 && (
        <Badge
          aria-hidden
          variant={mentions > 0 ? "destructive" : "secondary"}
          className="h-4 min-w-4 shrink-0 justify-center px-1 py-0 text-[10px] tabular-nums"
        >
          {shownUnread}
        </Badge>
      )}
    </>
  );

  return (
    <SidebarMenuSubItem className="group/channel flex flex-wrap items-center">
      <SidebarMenuSubButton asChild size="sm" isActive={active} className="min-w-0 flex-1 pr-1">
        {channel.member && voice ? (
          // A voice channel holds no messages: a click joins its call and opens its stage.
          <HoverPrefetchLink
            href={chatChannelPath(channel)}
            title={t("joinVoice", { name: channel.name })}
            onClick={() => {
              onJoin();
              onNavigate();
            }}
          >
            {content}
          </HoverPrefetchLink>
        ) : channel.member ? (
          <HoverPrefetchLink
            href={chatChannelPath(channel)}
            onClick={onNavigate}
          >
            {content}
          </HoverPrefetchLink>
        ) : (
          // A channel of a space the admin does not read: its content is hidden, so the row is no link.
          <span className="opacity-70" title={t("notMember")}>
            {content}
          </span>
        )}
      </SidebarMenuSubButton>
      {onChange && (
        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <button
              type="button"
              aria-label={t("rowActions", { name: channel.name })}
              className="text-muted-foreground hover:text-foreground hover:bg-sidebar-accent flex h-6 w-6 shrink-0 items-center justify-center opacity-0 group-hover/channel:opacity-100 focus-visible:opacity-100 data-[state=open]:opacity-100"
            >
              <MoreHorizontal className="h-3.5 w-3.5" />
            </button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" className="w-44">
            <DropdownMenuItem onClick={onChange}>
              <Pencil className="h-3.5 w-3.5" />
              {t("change")}
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      )}
      {voice && channel.member && (
        <VoiceParticipantList channelId={channel.id} channelName={channel.name} className="basis-full" />
      )}
    </SidebarMenuSubItem>
  );
}
