"use client";

import { useCallback, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { usePathname } from "@oba/shared/libs/i18n/navigation";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { useUpdateUserPreferences } from "@oba/shared/features/users/hooks/use-update-user-preferences";
import { useChatOpen } from "@/components/layout/use-chat-access";
import { listChatMembers, listChatSpaces, requireChatData } from "../api";
import {
  activeChatSpaceId,
  CHAT_COLLAPSED_SPACE_GROUPS_KEY,
  collapsedChatSpaceGroups,
  settleChatSpaceChoice,
  type ChatSpaceChoice,
  withChatSpaceGroupClosed,
} from "../lib/chat-space";
import { CHAT_KEYS } from "./query-keys";
import { useChatChannels } from "./use-chat-channels";
import { useChatOrganizationId } from "./use-chat-messages";

/**
 * The spaces the reader sees, by the organization's order: the ones they
 * read, and for OWNER and ADMIN every space. The rail reads it on every
 * page, so it waits until Chat is open in the organization.
 */
export function useChatSpaces() {
  const orgId = useChatOrganizationId();
  const chatOpen = useChatOpen();
  return useQuery({
    queryKey: CHAT_KEYS.spaces(orgId ?? ""),
    queryFn: async () => requireChatData(await listChatSpaces()),
    enabled: !!orgId && chatOpen,
  });
}

/** Everyone who reads the space; the space dialog offers only the others. */
export function useChatSpaceMembers(spaceId: string | undefined, enabled: boolean) {
  const orgId = useChatOrganizationId();
  return useQuery({
    queryKey: CHAT_KEYS.spaceMembers(orgId ?? "", spaceId ?? ""),
    queryFn: async () => requireChatData(await listChatMembers({ spaceId })),
    enabled: !!orgId && !!spaceId && enabled,
  });
}

/**
 * The space the channel column shows (a space id or `CHAT_PRIVATE_SPACE`),
 * and `choose`, which a rail pick calls with the path it opens. `channels` is
 * empty until its query has data, so a column reads `channelsQuery` before it
 * says that a space has none.
 */
export function useChatActiveSpace() {
  const pathname = usePathname();
  const { data: spaces = [] } = useChatSpaces();
  const channelsQuery = useChatChannels();
  const { data: channels = [] } = channelsQuery;
  const [picked, setPicked] = useState<ChatSpaceChoice | null>(null);
  // Settled while rendering, so a pick the reader navigated away from is never shown again.
  const choice = settleChatSpaceChoice(picked, pathname);
  if (choice !== picked) setPicked(choice);
  const activeSpaceId = activeChatSpaceId(pathname, channels, spaces, choice);
  const choose = useCallback((spaceId: string, atPath: string) => setPicked({ spaceId, atPath }), []);
  return { spaces, channels, channelsQuery, activeSpaceId, choose };
}

/**
 * The space groups the reader closed, kept in `userPreferences` so they stay
 * closed on every device. A toggle shows at once; after a failed save the
 * saved state shows again, with a toast.
 */
export function useChatCollapsedSpaceGroups() {
  const t = useTranslations("chat.spaces");
  const saved = useGetMe().data?.data?.userPreferences;
  const { mutateAsync: savePreferences } = useUpdateUserPreferences();
  // The choices whose save has not ended, shown over the saved state.
  const [pending, setPending] = useState<{ groupId: string; close: boolean }[]>([]);
  const collapsed = useMemo(
    () => pending.reduce((ids, { groupId, close }) => withChatSpaceGroupClosed(ids, groupId, close), collapsedChatSpaceGroups(saved)),
    [pending, saved],
  );

  const toggle = useCallback(
    async (groupId: string) => {
      // Decided from what is shown: the server's copy may differ, after a change on another device.
      const choice = { groupId, close: !collapsed.includes(groupId) };
      setPending((choices) => [...choices, choice]);
      try {
        await savePreferences((current) => ({
          ...current,
          [CHAT_COLLAPSED_SPACE_GROUPS_KEY]: withChatSpaceGroupClosed(collapsedChatSpaceGroups(current), groupId, choice.close),
        }));
      } catch (error) {
        console.error("[useChatCollapsedSpaceGroups] save failed:", error);
        toast.error(t("collapseSaveError"));
      } finally {
        setPending((choices) => choices.filter((other) => other !== choice));
      }
    },
    [collapsed, savePreferences, t],
  );

  return { collapsed: useMemo(() => new Set(collapsed), [collapsed]), toggle };
}
