"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { usePathname, useRouter } from "@oba/shared/libs/i18n/navigation";
import { SidebarGroup, useSidebar } from "@oba/ui/sky/sidebar";
import { Skeleton } from "@/components/ui/skeleton";
import { useCanManageChatChannels } from "@/features/chat/components/chat-channel-dialog";
import { ChatPrivateSpace } from "@/features/chat/components/chat-private-space";
import { ChatSpaceDialog } from "@/features/chat/components/chat-space-dialog";
import { ChatSpaceGroupDialog } from "@/features/chat/components/chat-space-group-dialog";
import { ChatSpaceGroups } from "@/features/chat/components/chat-space-groups";
import { ChatSpaceHeader } from "@/features/chat/components/chat-space-header";
import { ChatSpaceRail } from "@/features/chat/components/chat-space-rail";
import { useChatChannelListRealtime } from "@/features/chat/hooks/use-chat-realtime";
import { useChatActiveSpace, useChatSpaces } from "@/features/chat/hooks/use-chat-spaces";
import { chatChannelPath } from "@/features/chat/lib/chat-route";
import { CHAT_PRIVATE_SPACE, firstChatSpaceChannel } from "@/features/chat/lib/chat-space";
import type { ChatSpaceGroup } from "@/features/chat/schemas";
import { VoiceConnectedBar } from "@/features/voice/components/voice-connected-bar";
import { isChatShut, useChatAccess } from "./use-chat-access";

/**
 * The floating menu of every Chat page, laid out as Discord's: the rail of
 * spaces on the left and the channel column of the space in view beside it.
 * Picking a space opens its first text channel; the private space lists the
 * direct messages and group chats. Nothing is listed while Chat is shut in
 * the selected organization. The collapsed menu keeps the rail only.
 *
 * While the user is in a voice call, its bar stays at the foot of the rows.
 */
export function ChatMenu() {
  const chatClosed = isChatShut(useChatAccess());
  return (
    <>
      {!chatClosed && <SpacesMenu />}
      <VoiceConnectedBar />
    </>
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

  let column;
  if (activeSpaceId === CHAT_PRIVATE_SPACE && !spacesQuery.isPending) {
    column = spacesQuery.isError ? null : <ChatPrivateSpace activePath={pathname} onNavigate={closeMobile} />;
  } else if (space) {
    column = (
      <>
        <ChatSpaceHeader space={space} />
        {channelsQuery.isPending && <Skeleton className="m-2 h-8" />}
        {channelsQuery.data && (
          <ChatSpaceGroups
            space={space}
            channels={channels}
            onNavigate={closeMobile}
            onEditGroup={canManage ? setEditingGroup : undefined}
          />
        )}
        <ChatSpaceGroupDialog
          spaceId={editingGroup ? space.id : null}
          group={editingGroup ?? undefined}
          onClose={() => setEditingGroup(null)}
        />
      </>
    );
  } else if (spacesQuery.isPending) {
    column = <Skeleton className="m-2 h-8" />;
  }

  return (
    <SidebarGroup className="flex-row items-start gap-2 py-0">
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
      <div className="min-w-0 flex-1 group-data-[collapsible=icon]:hidden">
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
        {column}
      </div>
    </SidebarGroup>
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
