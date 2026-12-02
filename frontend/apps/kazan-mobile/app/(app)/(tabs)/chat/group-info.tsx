import { useLocalSearchParams, useRouter } from "expo-router";
import { LogOut, Trash2, UserMinus, UserPlus } from "lucide-react-native";
import * as React from "react";
import { Alert, View } from "react-native";

import { chatUserName } from "@/components/chat/chatDirectModel";
import { useChatDirectDisplay } from "@/components/chat/useChatDirectDisplay";
import { BottomSheet } from "@/components/kazan/BottomSheet";
import { EmptyState } from "@/components/kazan/EmptyState";
import { ListRow, ListSection } from "@/components/kazan/List";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { IconButton } from "@/components/ui/icon-button";
import { SkeletonRow } from "@/components/ui/skeleton";
import { TextField } from "@/components/ui/text-field";
import { toast } from "@/components/ui/toast";
import { useChatMeId } from "@/hooks/queries/chat";
import {
  useChatDirectConversation,
  useDeleteChatGroup,
  useLeaveChatGroup,
  useRemoveChatGroupMember,
  useRenameChatGroup,
} from "@/hooks/queries/chatDirect";
import { useOnlineWriteGuard } from "@/hooks/useOnlineWriteGuard";
import { useTranslation } from "@/i18n";
import { isApiError } from "@/lib/api";
import {
  CHAT_ERROR_CODES,
  CHAT_GROUP_MAX_MEMBERS,
  CHAT_GROUP_NAME_MAX,
  type ChatDirectConversation,
} from "@/lib/schemas/chat";

/**
 * A group chat's info (`channelId`): its name and members, the owner first.
 * Only the owner renames it, adds and removes people and deletes it; anyone
 * leaves it, as in WhatsApp, and an owner who leaves hands it to the member
 * who has been in it longest. Removing, leaving and deleting ask first.
 */
export default function GroupInfoSheet() {
  const { t } = useTranslation();
  const router = useRouter();
  const params = useLocalSearchParams<{ channelId: string }>();
  const channelId: string = params.channelId ?? "";
  const meId: string | undefined = useChatMeId();
  const query = useChatDirectConversation(channelId || null);
  const group: ChatDirectConversation | undefined = query.data;
  const display = useChatDirectDisplay(meId);
  const rename = useRenameChatGroup();
  const remove = useRemoveChatGroupMember();
  const leave = useLeaveChatGroup();
  const deleteGroup = useDeleteChatGroup();
  const online = useOnlineWriteGuard();
  const [name, setName] = React.useState<string | null>(null);

  const owner: boolean = !!group && !!meId && group.ownerId === meId;
  const shownName: string = name ?? group?.name ?? "";
  const nameTooLong: boolean = shownName.trim().length > CHAT_GROUP_NAME_MAX;
  const nameChanged: boolean = !!group && shownName.trim() !== (group.name ?? "");

  // Leaving or deleting ends the group for the reader: back to Chat.
  const leaveScreen = (): void => router.dismissTo("/chat");

  const confirmRemove = (userId: string, memberName: string): void => {
    if (!group || !online()) return;
    Alert.alert(
      t("chatDirectRemoveTitle", { name: memberName }),
      t("chatDirectRemoveBody", { name: memberName }),
      [
        { text: t("chatDirectCancel"), style: "cancel" },
        {
          text: t("chatDirectRemoveConfirm"),
          style: "destructive",
          onPress: () =>
            remove.mutate(
              { channelId: group.id, userId },
              { onSuccess: () => toast.success(t("chatDirectRemoved", { name: memberName })) }
            ),
        },
      ]
    );
  };

  const confirmLeave = (): void => {
    if (!group || !online()) return;
    Alert.alert(
      t("chatDirectLeaveTitle"),
      t(owner ? "chatDirectLeaveOwnerBody" : "chatDirectLeaveBody"),
      [
        { text: t("chatDirectCancel"), style: "cancel" },
        {
          text: t("chatDirectLeave"),
          style: "destructive",
          onPress: () =>
            leave.mutate(group.id, {
              onSuccess: () => {
                toast.success(t("chatDirectLeft"));
                leaveScreen();
              },
            }),
        },
      ]
    );
  };

  const confirmDelete = (): void => {
    if (!group || !online()) return;
    Alert.alert(t("chatDirectDeleteTitle"), t("chatDirectDeleteBody"), [
      { text: t("chatDirectCancel"), style: "cancel" },
      {
        text: t("chatDirectDelete"),
        style: "destructive",
        onPress: () =>
          deleteGroup.mutate(group.id, {
            onSuccess: () => {
              toast.success(t("chatDirectDeleted"));
              leaveScreen();
            },
          }),
      },
    ]);
  };

  // Deleted, left or removed: React Query keeps the last data, so this is checked before it.
  const gone: boolean = query.isError && isApiError(query.error, CHAT_ERROR_CODES.channelNotFound);

  const body = (() => {
    if (gone) {
      return <EmptyState title={t("chatDirectGone")} className="mt-8" />;
    }
    if (!group) {
      if (query.isError) {
        return (
          <EmptyState
            variant="error"
            title={t("chatDirectLoadError")}
            onAction={() => void query.refetch()}
            className="mt-8"
          />
        );
      }
      return (
        <ListSection>
          {[0, 1, 2].map((index) => (
            <SkeletonRow key={index} />
          ))}
        </ListSection>
      );
    }
    // The owner first, then the longest-standing members.
    const memberIds: string[] = [
      ...group.memberIds.filter((id) => id === group.ownerId),
      ...group.memberIds.filter((id) => id !== group.ownerId),
    ];
    return (
      <View className="gap-6 pb-6 pt-2">
        {owner ? (
          <View className="gap-2 px-4">
            <TextField
              label={t("chatDirectGroupName")}
              value={shownName}
              onChangeText={setName}
              placeholder={display.title(group)}
              error={
                nameTooLong ? t("chatNewChannelNameTooLong", { max: CHAT_GROUP_NAME_MAX }) : null
              }
              returnKeyType="done"
            />
            {nameChanged ? (
              <Button
                size="sm"
                disabled={nameTooLong}
                loading={rename.isPending}
                onPress={() =>
                  online() &&
                  rename.mutate(
                    { channelId: group.id, name: shownName.trim() },
                    { onSuccess: () => setName(null) }
                  )
                }
              >
                {t("chatDirectSaveName")}
              </Button>
            ) : null}
          </View>
        ) : null}
        <ListSection
          header={`${t("chatDirectMembers")} · ${t("chatDirectMemberCountOf", {
            count: group.memberIds.length,
            max: CHAT_GROUP_MAX_MEMBERS,
          })}`}
        >
          {memberIds.map((userId) => {
            const memberName: string = chatUserName(group.users[userId]) || t("chatUnknownMember");
            const isMe: boolean = userId === meId;
            const removeLabel: string = t("chatDirectRemove", { name: memberName });
            return (
              <ListRow
                key={userId}
                title={isMe ? t("chatDirectMe", { name: memberName }) : memberName}
                avatar={{ name: memberName }}
                accessory="none"
                trailing={
                  <View className="flex-row items-center gap-2">
                    {userId === group.ownerId ? <Badge>{t("chatDirectOwner")}</Badge> : null}
                    {owner && !isMe ? (
                      <IconButton
                        icon={UserMinus}
                        label={removeLabel}
                        iconClassName="text-destructive"
                        disabled={remove.isPending}
                        onPress={() => confirmRemove(userId, memberName)}
                      />
                    ) : null}
                  </View>
                }
                actions={
                  owner && !isMe
                    ? [
                        {
                          name: "remove",
                          label: removeLabel,
                          onAction: () => confirmRemove(userId, memberName),
                        },
                      ]
                    : undefined
                }
              />
            );
          })}
        </ListSection>
        <ListSection>
          {owner && group.memberIds.length < CHAT_GROUP_MAX_MEMBERS ? (
            <ListRow
              icon={UserPlus}
              title={t("chatDirectAddPeople")}
              onPress={() =>
                router.push({ pathname: "/chat/new-direct", params: { channelId: group.id } })
              }
            />
          ) : null}
          <ListRow
            icon={LogOut}
            title={t("chatDirectLeave")}
            destructive
            accessory="none"
            onPress={confirmLeave}
          />
          {owner ? (
            <ListRow
              icon={Trash2}
              title={t("chatDirectDelete")}
              destructive
              accessory="none"
              onPress={confirmDelete}
            />
          ) : null}
        </ListSection>
      </View>
    );
  })();

  return (
    <BottomSheet
      title={group ? display.title(group) : t("chatDirectInfo")}
      cancelLabel={t("chatClose")}
      scroll
    >
      {body}
    </BottomSheet>
  );
}
