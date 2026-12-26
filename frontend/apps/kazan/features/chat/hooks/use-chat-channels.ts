"use client";

import { createContext, useContext } from "react";
import { useQuery } from "@tanstack/react-query";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { usePathname } from "@oba/shared/libs/i18n/navigation";
import { listChatChannels, requireChatData } from "../api";
import { useKazanOpen } from "@/components/layout/use-kazan-access";
import { chatRouteChannel } from "../lib/chat-route";
import { CHAT_KEYS } from "./query-keys";
import { useChatOrganizationId } from "./use-chat-messages";

// ── Queries ─────────────────────────────────────────────────────────

/**
 * The channels the reader sees, in creation order: every public channel, the
 * private channels the reader is on, and for OWNER and ADMIN every private
 * channel (`member` false until they add themselves). The sidebar reads it on
 * every page, so it waits until Kazan is open in the organization.
 */
export function useChatChannels() {
  const orgId = useChatOrganizationId();
  const kazanOpen = useKazanOpen();
  return useQuery({
    queryKey: CHAT_KEYS.channels(orgId ?? ""),
    queryFn: async () => requireChatData(await listChatChannels()),
    enabled: !!orgId && kazanOpen,
  });
}

/**
 * The channel the chat view shows: the one its path names (`/daily-updates`,
 * `/pull-requests`), looked up in the cached channel list. Undefined until
 * the list is loaded, on any other path, and while the organization holds no
 * channel of that purpose. Until then the queries of a channel stay
 * disabled, so no render reads a channel the reader would not open.
 */
export function useChatOpenChannelId(): string | undefined {
  const pathname = usePathname();
  const { data: channels } = useChatChannels();
  return channels ? chatRouteChannel(pathname, channels)?.id : undefined;
}

const ChatReadableChannelContext = createContext<string | undefined>(undefined);

/** Given by the chat view: the ID of the open channel once the reader can read it. */
export const ChatReadableChannelProvider = ChatReadableChannelContext.Provider;

/**
 * The open channel the reader can read, for everything that writes to it
 * (send, attachments, typing, the outbox, marking read). Unlike
 * `useChatOpenChannelId` it is undefined while the path names a channel the
 * reader cannot read or has lost, so no write goes to a channel the view is
 * about to replace.
 */
export function useChatReadableChannelId(): string | undefined {
  return useContext(ChatReadableChannelContext);
}

/** True for an OWNER or ADMIN of the chat's organization, who manage the pull request shares of others. */
export function useCanManageChatChannels(): boolean {
  const orgId = useChatOrganizationId();
  const { data: meResponse } = useGetMe();
  const role = meResponse?.data?.organizations?.find((organization) => organization.id === orgId)?.role;
  return role === "OWNER" || role === "ADMIN";
}
