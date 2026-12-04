import { useLocalSearchParams, useRouter } from "expo-router";
import * as React from "react";
import { View } from "react-native";

import { chatMemberName } from "@/components/chat/chatDisplay";
import { chatMemberPickBlocked, chatMemberPickSubtitle } from "@/components/chat/chatMembersModel";
import { BottomSheet } from "@/components/kazan/BottomSheet";
import { EmptyState, InlineError } from "@/components/kazan/EmptyState";
import { ListRow, ListSection } from "@/components/kazan/List";
import { SearchField } from "@/components/kazan/SearchField";
import { SkeletonRow } from "@/components/ui/skeleton";
import { Text } from "@/components/ui/text";
import { TextField } from "@/components/ui/text-field";
import { useChatMeId, useChatMembers } from "@/hooks/queries/chat";
import {
  useAddChatGroupMembers,
  useChatDirectConversation,
  useCreateChatGroup,
  useOpenChatDirect,
} from "@/hooks/queries/chatDirect";
import { useOnlineWriteGuard } from "@/hooks/useOnlineWriteGuard";
import { useTranslation } from "@/i18n";
import {
  CHAT_GROUP_MAX_MEMBERS,
  CHAT_GROUP_NAME_MAX,
  type ChatDirectConversation,
  type ChatMemberResponse,
} from "@/lib/schemas/chat";

/**
 * Starts a conversation: one person picked opens the direct message with
 * them (the one they share, or a new one), more make a group the reader owns,
 * named or called after its members. With `channelId` it adds people to that
 * group instead. Guests cannot be messaged, and members without Kazan show
 * why they cannot be picked. A group holds at most 32 people.
 */
export default function NewDirectSheet() {
  const { t } = useTranslation();
  const router = useRouter();
  const params = useLocalSearchParams<{ channelId?: string }>();
  const addTo: string | null = params.channelId || null;
  const meId: string | undefined = useChatMeId();
  const membersQuery = useChatMembers();
  const group: ChatDirectConversation | undefined = useChatDirectConversation(addTo).data;
  const openDirect = useOpenChatDirect();
  const createGroup = useCreateChatGroup();
  const addMembers = useAddChatGroupMembers();
  const online = useOnlineWriteGuard();
  const [search, setSearch] = React.useState<string>("");
  const [selected, setSelected] = React.useState<string[]>([]);
  const [name, setName] = React.useState<string>("");

  const inGroup: Set<string> = React.useMemo(
    () => new Set<string>(group?.memberIds ?? []),
    [group]
  );
  // The reader is in every conversation already.
  const room: number = addTo ? CHAT_GROUP_MAX_MEMBERS - inGroup.size : CHAT_GROUP_MAX_MEMBERS - 1;
  const needle: string = search.trim().toLowerCase();
  const candidates: ChatMemberResponse[] = (membersQuery.data ?? []).filter(
    (member) =>
      member.userId !== meId &&
      member.role !== "GUEST" &&
      !inGroup.has(member.userId) &&
      (!needle ||
        chatMemberName(member).toLowerCase().includes(needle) ||
        (member.email ?? "").toLowerCase().includes(needle))
  );
  const pending: boolean = openDirect.isPending || createGroup.isPending || addMembers.isPending;
  const nameTooLong: boolean = name.trim().length > CHAT_GROUP_NAME_MAX;

  const toggle = (userId: string, checked: boolean): void => {
    setSelected((current: string[]) => {
      if (!checked) return current.filter((known) => known !== userId);
      return current.length >= room ? current : [...current, userId];
    });
  };

  const open = (conversation: ChatDirectConversation): void => {
    router.replace({
      pathname: "/chat/direct/[channelId]",
      params: { channelId: conversation.id },
    });
  };

  const confirm = (): void => {
    if (selected.length === 0 || nameTooLong || !online()) return;
    if (addTo) {
      addMembers.mutate(
        { channelId: addTo, userIds: selected },
        { onSuccess: () => router.back() }
      );
      return;
    }
    if (selected.length === 1) {
      openDirect.mutate(selected[0] as string, { onSuccess: open });
      return;
    }
    createGroup.mutate({ name: name.trim() || null, userIds: selected }, { onSuccess: open });
  };

  const list = (() => {
    if (membersQuery.isError && !membersQuery.data) {
      return (
        <InlineError
          message={t("chatNewChannelMembersError")}
          onRetry={() => void membersQuery.refetch()}
          className="mx-4 mt-4"
        />
      );
    }
    if (!membersQuery.data) {
      return (
        <ListSection>
          {[0, 1, 2].map((index) => (
            <SkeletonRow key={index} />
          ))}
        </ListSection>
      );
    }
    if (candidates.length === 0) {
      return <EmptyState title={t("chatDirectNoPeople")} className="mt-6" />;
    }
    return (
      <ListSection header={t("chatDirectPeopleLabel")}>
        {candidates.map((member) => {
          const memberName: string = chatMemberName(member) || t("chatUnknownMember");
          const checked: boolean = selected.includes(member.userId);
          const blocked: boolean =
            chatMemberPickBlocked(member, checked) || (!checked && selected.length >= room);
          return (
            <ListRow
              key={member.userId}
              title={memberName}
              subtitle={chatMemberPickSubtitle(
                member.email,
                chatMemberPickBlocked(member, checked),
                t("memberNoKazanAccess")
              )}
              avatar={{ name: memberName, online: member.online }}
              accessory="checkbox"
              checked={checked}
              disabled={pending || blocked}
              onCheckedChange={(next: boolean) => toggle(member.userId, next)}
              onPress={() => toggle(member.userId, !checked)}
            />
          );
        })}
      </ListSection>
    );
  })();

  const confirmLabel: string = addTo
    ? t("chatDirectAdd")
    : selected.length > 1
      ? t("chatDirectCreateGroup")
      : t("chatDirectStartChat");

  return (
    <BottomSheet
      title={t(addTo ? "chatDirectAddPeople" : "chatDirectNewMessage")}
      cancelLabel={t("chatCancel")}
      confirmLabel={confirmLabel}
      onConfirm={confirm}
      confirmDisabled={selected.length === 0 || nameTooLong}
      confirmLoading={pending}
      scroll
    >
      <View className="gap-3 pb-6 pt-2">
        <Text variant="footnote" className="px-4 text-muted-foreground">
          {addTo
            ? t("chatDirectMemberCountOf", { count: inGroup.size, max: CHAT_GROUP_MAX_MEMBERS })
            : t("chatDirectPickerHint")}
        </Text>
        <SearchField label={t("chatDirectPeopleSearch")} value={search} onChangeText={setSearch} />
        {!addTo && selected.length > 1 ? (
          <View className="px-4">
            <TextField
              label={t("chatDirectGroupName")}
              value={name}
              onChangeText={setName}
              placeholder={t("chatDirectGroupNamePlaceholder")}
              error={
                nameTooLong ? t("chatNewChannelNameTooLong", { max: CHAT_GROUP_NAME_MAX }) : null
              }
              returnKeyType="done"
            />
          </View>
        ) : null}
        <Text variant="caption" className="px-4 text-muted-foreground">
          {selected.length === 0
            ? t("chatDirectSelectedNone")
            : t("chatDirectSelected", { count: selected.length })}
        </Text>
        {list}
      </View>
    </BottomSheet>
  );
}
