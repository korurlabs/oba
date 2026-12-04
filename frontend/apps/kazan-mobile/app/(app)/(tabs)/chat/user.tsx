import { useLocalSearchParams, useRouter } from "expo-router";
import { Mail, MessageCircle, Send } from "lucide-react-native";
import * as React from "react";
import { Linking, View } from "react-native";

import { chatMemberName } from "@/components/chat/chatDisplay";
import { BottomSheet } from "@/components/kazan/BottomSheet";
import { ListRow, ListSection } from "@/components/kazan/List";
import { Avatar } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { IconButton } from "@/components/ui/icon-button";
import { Text } from "@/components/ui/text";
import { toast } from "@/components/ui/toast";
import { TextField } from "@/components/ui/text-field";
import { useChatMeId, useChatMembers } from "@/hooks/queries/chat";
import { useOpenChatDirect } from "@/hooks/queries/chatDirect";
import { useSendChatMessage } from "@/hooks/queries/chatMutations";
import { useOnlineWriteGuard } from "@/hooks/useOnlineWriteGuard";
import { useTranslation, type TranslationKey } from "@/i18n";
import { hasKazanAccess } from "@/lib/kazanAccess";
import {
  CHAT_MESSAGE_MAX_LENGTH,
  type ChatDirectConversation,
  type ChatMemberResponse,
} from "@/lib/schemas/chat";

const ROLE_LABEL: Record<string, TranslationKey> = {
  OWNER: "chatUserRoleOwner",
  ADMIN: "chatUserRoleAdmin",
  MEMBER: "chatUserRoleMember",
  GUEST: "chatUserRoleGuest",
};

/**
 * A person's card (`userId`), opened from their avatar or name on a message:
 * who they are, whether they are online, their role and email, Message and
 * a quick message, as in Teams. Either opens the direct message with them,
 * the one they already share with the reader or a new one, at its newest
 * message. Nobody messages themself, a guest or a member without Kazan, so
 * the card leaves Message out for them.
 */
export default function ChatUserSheet() {
  const { t } = useTranslation();
  const router = useRouter();
  const params = useLocalSearchParams<{ userId: string; channelId?: string }>();
  const userId: string = params.userId ?? "";
  // The direct conversation the sheet was opened from, if any.
  const fromChannelId: string | null = params.channelId || null;
  const meId: string | undefined = useChatMeId();
  const members = useChatMembers();
  const openDirect = useOpenChatDirect();
  const { send } = useSendChatMessage();
  const online = useOnlineWriteGuard();
  const [text, setText] = React.useState<string>("");

  const member: ChatMemberResponse | undefined = members.data?.find(
    (candidate) => candidate.userId === userId
  );
  const name: string = (member && chatMemberName(member)) || t("chatUnknownMember");
  const messageable: boolean =
    !!member && userId !== meId && member.role !== "GUEST" && hasKazanAccess(member);

  const message = (content: string): void => {
    if (!online()) return;
    openDirect.mutate(userId, {
      onSuccess: (conversation: ChatDirectConversation) => {
        const trimmed: string = content.trim();
        if (trimmed) {
          send({
            content: trimmed,
            channelId: conversation.id,
            threadId: null,
            replyToMessageId: null,
            files: [],
          });
        }
        // Opened from this very conversation: back to it, not a second copy of it.
        if (conversation.id === fromChannelId) {
          router.back();
          return;
        }
        router.replace({
          pathname: "/chat/direct/[channelId]",
          params: { channelId: conversation.id },
        });
      },
    });
  };

  const status: string = member
    ? [
        t(member.online ? "chatUserOnline" : "chatUserOffline"),
        t(ROLE_LABEL[member.role] ?? "chatUserRoleMember"),
      ].join(" · ")
    : t("chatUserFormerMember");

  return (
    <BottomSheet title={name} cancelLabel={t("chatClose")} scroll>
      <View className="gap-5 pb-6 pt-2">
        <View className="flex-row items-center gap-4 px-4">
          <Avatar name={name} size="lg" online={member?.online} />
          <View className="flex-1">
            <Text variant="headline" numberOfLines={1}>
              {userId === meId ? t("chatDirectMe", { name }) : name}
            </Text>
            <Text variant="footnote" className="text-muted-foreground">
              {status}
            </Text>
          </View>
          {messageable ? (
            <IconButton
              icon={MessageCircle}
              label={t("chatDirectMessagePerson", { name })}
              disabled={openDirect.isPending}
              onPress={() => message("")}
            />
          ) : null}
        </View>
        {messageable ? (
          <View className="flex-row items-end gap-2 px-4">
            <View className="flex-1">
              <TextField
                label={t("chatUserQuickMessage")}
                value={text}
                onChangeText={setText}
                placeholder={t("chatUserQuickMessage")}
                maxLength={CHAT_MESSAGE_MAX_LENGTH}
                returnKeyType="send"
                onSubmitEditing={() => text.trim() && message(text)}
              />
            </View>
            <Button
              size="sm"
              disabled={!text.trim()}
              loading={openDirect.isPending}
              onPress={() => message(text)}
              accessibilityLabel={t("chatUserSend")}
            >
              <Send size={16} color="white" />
            </Button>
          </View>
        ) : null}
        {member?.email ? (
          <ListSection>
            <ListRow
              icon={Mail}
              title={member.email}
              onPress={() =>
                Linking.openURL(`mailto:${member.email}`).catch((error: unknown) => {
                  // No mail app on the device: say so instead of doing nothing.
                  console.warn(
                    "[chat-user] opening a mail link failed",
                    error instanceof Error ? error.message : error
                  );
                  toast.error(t("chatOpenLinkFailed"));
                })
              }
            />
          </ListSection>
        ) : null}
      </View>
    </BottomSheet>
  );
}
