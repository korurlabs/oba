import { useLocalSearchParams } from "expo-router";
import { Hash, Lock, Plus } from "lucide-react-native";
import * as React from "react";
import { View } from "react-native";

import { chatCanModerate } from "@/components/chat/chatMessageActions";
import {
  chatChannelUnread,
  chatDefaultSpace,
  chatSpaceSections,
  chatSwitcherChannels,
  type ChatSpaceSection,
} from "@/components/chat/chatScreenModel";
import { requestChatScreen } from "@/components/chat/chatScreenRequests";
import { BottomSheet, useSheet } from "@/components/kazan/BottomSheet";
import { EmptyState, InlineError } from "@/components/kazan/EmptyState";
import { ListRow, ListSection } from "@/components/kazan/List";
import { Input } from "@/components/ui/input";
import { SkeletonRow } from "@/components/ui/skeleton";
import { useThemeColors } from "@/components/ui/use-theme-colors";
import { useChatChannels, useChatSpaces, useChatUnread } from "@/hooks/queries/chat";
import { useOrganizationRole } from "@/hooks/useOrganizationRole";
import { useTranslation } from "@/i18n";
import {
  ChatChannelVisibility,
  type ChatChannelResponse,
  type ChatSpace,
} from "@/lib/schemas/chat";

/**
 * The channel switcher, opened from a channel's title: the channels of that
 * channel's space as the server lays them out, with their unread counts, and
 * a search over every space. Owners and admins, who read every space, also
 * find New channel here. A private channel stays closed to anyone not on it.
 */
export default function ChannelSwitcherSheet() {
  const { t } = useTranslation();
  return (
    <BottomSheet title={t("chatSectionChats")} cancelLabel={t("chatClose")} scroll>
      <ChannelSwitcherContent />
    </BottomSheet>
  );
}

function ChannelSwitcherContent() {
  const { t } = useTranslation();
  const colors = useThemeColors();
  const { dismiss } = useSheet();
  const params = useLocalSearchParams<{ channelId: string }>();
  const currentId: string = params.channelId ?? "";
  const query = useChatChannels();
  const channels: ChatChannelResponse[] = React.useMemo(() => query.data ?? [], [query.data]);
  const spaces: ChatSpace[] = useChatSpaces().data ?? [];
  const unread = useChatUnread().data;
  const canManage: boolean = chatCanModerate(useOrganizationRole());
  const [search, setSearch] = React.useState<string>("");
  const currentSpaceId: string | null | undefined = channels.find(
    (channel) => channel.id === currentId
  )?.spaceId;
  const space: ChatSpace | null =
    spaces.find((candidate) => candidate.id === currentSpaceId) ?? chatDefaultSpace(spaces);

  // A search looks through every space; otherwise the current space shows in its layout.
  const sections: ChatSpaceSection[] = React.useMemo(() => {
    if (!search.trim()) return chatSpaceSections(channels, space);
    const found: ChatChannelResponse[] = chatSwitcherChannels(channels, search);
    return found.length > 0 ? [{ group: null, channels: found }] : [];
  }, [channels, space, search]);

  const open = (channel: ChatChannelResponse): void => {
    if (channel.id !== currentId) {
      requestChatScreen({ kind: "switch", channelId: currentId, toChannelId: channel.id });
    }
    dismiss();
  };

  const body = (() => {
    if (query.isPending) {
      return (
        <ListSection>
          {[0, 1, 2].map((index) => (
            <SkeletonRow key={index} />
          ))}
        </ListSection>
      );
    }
    if (query.isError && channels.length === 0) {
      return (
        <InlineError
          message={t("chatChannelsError")}
          onRetry={() => void query.refetch()}
          className="mx-4 mt-4"
        />
      );
    }
    if (sections.length === 0) {
      return <EmptyState title={t("chatSwitcherEmpty")} className="mt-8" />;
    }
    return sections.map((section) => (
      <ListSection
        key={section.group?.id ?? "ungrouped"}
        header={
          section.group?.name ?? (search.trim() ? null : space?.name) ?? t("chatSwitcherTitle")
        }
      >
        {section.channels.map((channel) => {
          const channelUnread = chatChannelUnread(unread, channel.id);
          const isPrivate: boolean = channel.visibility === ChatChannelVisibility.PRIVATE;
          // Owners and admins read every space; anyone else reads only their own.
          // A private channel stays closed to a non-member, an owner or admin included.
          const readable: boolean = channel.member || (canManage && !isPrivate);
          return (
            <ListRow
              key={channel.id}
              icon={isPrivate ? Lock : Hash}
              title={channel.name}
              subtitle={channel.member || !isPrivate ? undefined : t("chatPrivateNotMember")}
              badge={channelUnread?.unread}
              mentions={channelUnread?.mentionCount}
              unread={(channelUnread?.unread ?? 0) > 0}
              accessory="none"
              active={channel.id === currentId}
              disabled={!readable}
              onPress={readable ? () => open(channel) : undefined}
            />
          );
        })}
      </ListSection>
    ));
  })();

  return (
    <View className="pb-6 pt-2">
      <View className="px-4">
        <Input
          value={search}
          onChangeText={setSearch}
          placeholder={t("chatSwitcherSearch")}
          placeholderTextColor={colors.mutedForeground}
          accessibilityLabel={t("chatSwitcherSearch")}
          autoCorrect={false}
          autoCapitalize="none"
          returnKeyType="search"
          clearButtonMode="while-editing"
        />
      </View>
      {body}
      {canManage && currentId ? (
        <ListSection>
          <ListRow
            title={t("chatNewChannel")}
            icon={Plus}
            accessory="none"
            onPress={() => {
              requestChatScreen({ kind: "newChannel", channelId: currentId });
              dismiss();
            }}
          />
        </ListSection>
      ) : null}
    </View>
  );
}
