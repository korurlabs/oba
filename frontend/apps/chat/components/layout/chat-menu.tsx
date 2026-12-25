"use client";

import { useTranslations } from "next-intl";
import {
  SidebarGroup,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarMenu,
} from "@oba/ui/sky/sidebar";
import { useChatChannelListRealtime } from "@/features/chat/hooks/use-chat-realtime";
import { VoiceConnectedBar } from "@/features/voice/components/voice-connected-bar";
import { ChatNavItem } from "./sidebar-chat-nav";

/**
 * The floating menu of every Chat page: the Chats row with its unread badge
 * and the channels under it. The channel list hides while Chat is shut in
 * the selected organization.
 *
 * While the user is in a voice call, its bar stays at the foot of the rows,
 * in view however far the rows scroll.
 */
export function ChatMenu() {
  const t = useTranslations("sidebar");

  return (
    <>
      <SidebarGroup className="py-0">
        <SidebarGroupLabel>{t("navigation")}</SidebarGroupLabel>
        <SidebarGroupContent>
          <SidebarMenu className="gap-0.5">
            <ChatNavItem />
          </SidebarMenu>
        </SidebarGroupContent>
      </SidebarGroup>
      <VoiceConnectedBar />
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
