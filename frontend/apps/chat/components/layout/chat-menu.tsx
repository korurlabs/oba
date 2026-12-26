"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { usePathname, useRouter } from "@oba/shared/libs/i18n/navigation";
import { cn } from "@oba/ui/lib/utils";
import { useSidebar } from "@oba/ui/sky/sidebar";
import { Skeleton } from "@/components/ui/skeleton";
import { ChatColumnHeader } from "@/features/chat/components/chat-column-header";
import { ChatChannelDialog, useCanManageChatChannels } from "@/features/chat/components/chat-channel-dialog";
import {
  ChatPrivateSpace,
  ChatPrivateSpaceHeader,
} from "@/features/chat/components/chat-private-space";
import { ChatSpaceDialog } from "@/features/chat/components/chat-space-dialog";
import { ChatSpaceGroupDialog } from "@/features/chat/components/chat-space-group-dialog";
import { ChatSpaceGroups } from "@/features/chat/components/chat-space-groups";
import { ChatSpaceHeader } from "@/features/chat/components/chat-space-header";
import { ChatSpaceRail } from "@/features/chat/components/chat-space-rail";
import { ChatUserPanel } from "@/features/chat/components/chat-user-panel";
import { useChatChannelListRealtime } from "@/features/chat/hooks/use-chat-realtime";
import { useChatActiveSpace, useChatSpaces } from "@/features/chat/hooks/use-chat-spaces";
import { chatChannelPath } from "@/features/chat/lib/chat-route";
import { CHAT_PRIVATE_SPACE, firstChatSpaceChannel } from "@/features/chat/lib/chat-space";
import type { ChatSpaceGroup } from "@/features/chat/schemas";
import { VoiceConnectedBar } from "@/features/voice/components/voice-connected-bar";
import { useVoiceSession } from "@/features/voice/components/voice-session-provider";
import { isChatShut, useChatAccess } from "./use-chat-access";

const COLUMN =
  "bg-chat-side border-chat-border flex w-60 min-w-0 shrink flex-col border-r [--chat-surface:var(--chat-side)]";

/**
 * The menu of every Chat page: the rail of spaces at the window's edge and
 * the channel column of the space in view beside it, both over the full
 * height. Picking a space opens its first text channel; the private space
 * lists the direct messages and group chats. The column's rows scroll, and
 * the voice call the user is in and the user themselves stay at its foot.
 * Nothing is listed while Chat is shut in the selected organization; a call
 * that is still up then keeps its bar, so it can be left.
 */
export function ChatMenu() {
  const chatClosed = isChatShut(useChatAccess());
  const { channel: call } = useVoiceSession();
  if (!chatClosed) return <SpacesMenu />;
  if (!call) return null;
  return (
    <div className={cn(COLUMN, "justify-end")}>
      <VoiceConnectedBar />
      <ChatUserPanel />
    </div>
  );
}

function SpacesMenu() {
  const t = useTranslations("chat");
  const router = useRouter();
  const pathname = usePathname();
  const { setOpenMobile } = useSidebar();
  const spacesQuery = useChatSpaces();
  const { spaces, channels, channelsQuery, activeSpaceId, choose } = useChatActiveSpace();
  const space = spaces.find((candidate) => candidate.id === activeSpaceId);
  // One failed list at a time: the spaces first, without which no channel can be placed.
  const failed = [spacesQuery, channelsQuery].find((query) => query.isError);
  const closeMobile = () => setOpenMobile(false);
  const canManage = useCanManageChatChannels();
  const [creatingSpace, setCreatingSpace] = useState(false);
  const [editingGroup, setEditingGroup] = useState<ChatSpaceGroup | null>(null);
  const [groupForChannel, setGroupForChannel] = useState<ChatSpaceGroup | null>(null);

  const select = (spaceId: string) => {
    const picked = spaces.find((candidate) => candidate.id === spaceId);
    const first = picked ? firstChatSpaceChannel(picked, channels) : undefined;
    if (!first) {
      choose(spaceId, pathname);
      return;
    }
    const path = chatChannelPath(first);
    choose(spaceId, path);
    router.push(path);
  };

  let header = <ChatColumnHeader title="" meta={null} />;
  let rows;
  if (activeSpaceId === CHAT_PRIVATE_SPACE && !spacesQuery.isPending) {
    header = <ChatPrivateSpaceHeader />;
    rows = spacesQuery.isError ? null : (
      <ChatPrivateSpace activePath={pathname} onNavigate={closeMobile} />
    );
  } else if (space) {
    header = <ChatSpaceHeader key={space.id} space={space} />;
    rows = (
      <>
        {channelsQuery.isPending && <Skeleton className="m-2 h-8" />}
        {channelsQuery.data && (
          <ChatSpaceGroups
            space={space}
            channels={channels}
            onNavigate={closeMobile}
            onEditGroup={canManage ? setEditingGroup : undefined}
            onCreateChannel={canManage ? setGroupForChannel : undefined}
          />
        )}
        <ChatChannelDialog
          open={!!groupForChannel}
          onOpenChange={(open) => !open && setGroupForChannel(null)}
          spaceId={space.id}
          spaceGroupId={groupForChannel?.id}
          onCreated={(channel) => router.push(chatChannelPath(channel))}
        />
        <ChatSpaceGroupDialog
          spaceId={editingGroup ? space.id : null}
          group={editingGroup ?? undefined}
          onClose={() => setEditingGroup(null)}
        />
      </>
    );
  } else if (spacesQuery.isPending) {
    rows = <Skeleton className="m-2 h-8" />;
  }

  return (
    <>
      <ChatSpaceRail
        spaces={spaces}
        activeSpaceId={activeSpaceId}
        onSelect={select}
        onCreate={canManage ? () => setCreatingSpace(true) : undefined}
      />
      <ChatSpaceDialog
        open={creatingSpace}
        onOpenChange={setCreatingSpace}
        // A new space has no channel yet, so it is shown without opening one.
        onCreated={(created) => choose(created.id, pathname)}
      />
      <aside
        aria-label={t("spaces.columnLabel")}
        className={COLUMN}
      >
        {header}
        <div className="min-h-0 flex-1 [scrollbar-width:thin] overflow-x-hidden overflow-y-auto px-2 pt-1 pb-2">
          {failed && (
            <p className="text-muted-foreground flex items-center gap-2 px-2 py-2 text-xs">
              {t(failed === spacesQuery ? "spaces.loadError" : "channels.loadError")}
              <button
                type="button"
                className="text-foreground underline-offset-2 hover:underline"
                disabled={failed.isFetching}
                onClick={() => void failed.refetch()}
              >
                {t("spaces.retry")}
              </button>
            </p>
          )}
          {rows}
        </div>
        <VoiceConnectedBar />
        <ChatUserPanel />
      </aside>
    </>
  );
}

/**
 * Keeps the channel list and the unread counts live on every page. It sits
 * outside the menu, because below 768px the menu is an off-canvas sheet whose
 * content is unmounted while the sheet is closed. Renders nothing.
 */
export function ChatChannelListRealtimeSync() {
  useChatChannelListRealtime();
  return null;
}
