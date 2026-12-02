import { Stack, useRouter } from "expo-router";
import { MessageCircle, SquarePen } from "lucide-react-native";
import * as React from "react";
import { FlatList, ScrollView, View } from "react-native";

import { chatMemberName, chatMessageSnippet } from "@/components/chat/chatDisplay";
import { chatUserName } from "@/components/chat/chatDirectModel";
import { ChatDirectRow } from "@/components/chat/ChatDirectRow";
import { useChatDirectDisplay } from "@/components/chat/useChatDirectDisplay";
import { EmptyState } from "@/components/kazan/EmptyState";
import { ListRow, ListSection, ListSectionRow } from "@/components/kazan/List";
import { SearchField } from "@/components/kazan/SearchField";
import { IconButton } from "@/components/ui/icon-button";
import { SkeletonRow } from "@/components/ui/skeleton";
import { hasKazanAccess } from "@/lib/kazanAccess";
import { useChatMeId, useChatMembers } from "@/hooks/queries/chat";
import {
  useChatDirectConversations,
  useChatDirectSearch,
  useChatDirectUnread,
  useOpenChatDirect,
} from "@/hooks/queries/chatDirect";
import { useDebouncedSearch } from "@/hooks/useDebouncedSearch";
import { useDates } from "@/hooks/useDates";
import { useTranslation } from "@/i18n";
import {
  CHAT_SEARCH_MIN,
  type ChatDirectConversation,
  type ChatMemberResponse,
} from "@/lib/schemas/chat";

/** How many people the search offers at most. */
const PEOPLE_LIMIT = 8;
/** How long a found message's line gets before it is cut. */
const SNIPPET_MAX = 140;

/**
 * Every direct message and group chat of the reader, most recent first, with
 * New message in the bar. The search finds the conversations by title, the
 * people of the organization by name or email (a tap opens the direct
 * message with them, the shared one or a new one), and the messages of the
 * reader's own conversations: a tap opens the conversation at that message.
 */
export default function ChatDirectInboxScreen() {
  const { t } = useTranslation();
  const router = useRouter();
  const dates = useDates();
  const meId: string | undefined = useChatMeId();
  const conversations = useChatDirectConversations();
  const unread = useChatDirectUnread();
  const display = useChatDirectDisplay(meId);
  const members = useChatMembers();
  const openDirect = useOpenChatDirect();
  const [committed, setCommitted] = React.useState<string>("");
  const [text, setText] = useDebouncedSearch(committed, setCommitted);
  const needle: string = text.trim().toLowerCase();
  const found = useChatDirectSearch(committed);

  const all: ChatDirectConversation[] = React.useMemo(
    () => conversations.data ?? [],
    [conversations.data]
  );
  const shown: ChatDirectConversation[] = needle
    ? all.filter((conversation) => display.title(conversation).toLowerCase().includes(needle))
    : all;
  const byId = React.useMemo(
    () => new Map<string, ChatDirectConversation>(all.map((c) => [c.id, c])),
    [all]
  );
  // People already shown as a matching direct message are not listed twice.
  const people: ChatMemberResponse[] = React.useMemo(() => {
    if (!needle) return [];
    const inShown = new Set<string>(
      shown.filter((c) => c.kind === "ONE_TO_ONE").flatMap((c) => c.memberIds)
    );
    return (members.data ?? [])
      .filter(
        (member) =>
          member.userId !== meId &&
          !inShown.has(member.userId) &&
          member.role !== "GUEST" &&
          hasKazanAccess(member) &&
          (chatMemberName(member).toLowerCase().includes(needle) ||
            (member.email ?? "").toLowerCase().includes(needle))
      )
      .slice(0, PEOPLE_LIMIT);
  }, [members.data, shown, needle, meId]);

  const open = (channelId: string, message?: string): void =>
    router.push({
      pathname: "/chat/direct/[channelId]",
      params: message ? { channelId, message } : { channelId },
    });

  const header = (
    <Stack.Screen
      options={{
        headerRight: () => (
          <IconButton
            icon={SquarePen}
            label={t("chatDirectNewMessage")}
            onPress={() => router.push("/chat/new-direct")}
          />
        ),
      }}
    />
  );

  const body = (() => {
    if (conversations.isPending) {
      return (
        <ListSection>
          {[0, 1, 2, 3].map((index) => (
            <SkeletonRow key={index} />
          ))}
        </ListSection>
      );
    }
    if (conversations.isError && !conversations.data) {
      return (
        <EmptyState
          variant="error"
          title={t("chatDirectLoadError")}
          onAction={() => void conversations.refetch()}
          className="mt-16"
        />
      );
    }
    if (!needle) {
      // Not searching, with conversations: the FlatList below draws them.
      return (
        <EmptyState
          icon={MessageCircle}
          title={t("chatDirectEmptyTitle")}
          message={t("chatDirectEmptyDescription")}
          actionLabel={t("chatDirectNewMessage")}
          onAction={() => router.push("/chat/new-direct")}
          className="mt-16"
        />
      );
    }
    const searching: boolean = needle.length >= CHAT_SEARCH_MIN;
    const messages = found.data ?? [];
    const settled: boolean = !found.isFetching && committed.trim().toLowerCase() === needle;
    return (
      <>
        {shown.length > 0 ? (
          <ListSection header={t("chatDirectSectionConversations")}>
            {shown.map((conversation) => (
              <ChatDirectRow
                key={conversation.id}
                conversation={conversation}
                display={display}
                meId={meId}
                unread={unread.byId.get(conversation.id) ?? 0}
                onPress={() => open(conversation.id)}
              />
            ))}
          </ListSection>
        ) : null}
        {people.length > 0 ? (
          <ListSection header={t("chatDirectSectionPeople")}>
            {people.map((member) => {
              const name: string = chatMemberName(member) || t("chatUnknownMember");
              return (
                <ListRow
                  key={member.userId}
                  title={name}
                  subtitle={member.email ?? undefined}
                  avatar={{ name, online: member.online }}
                  disabled={openDirect.isPending}
                  accessibilityHint={t("chatDirectMessagePerson", { name })}
                  onPress={() =>
                    openDirect.mutate(member.userId, {
                      onSuccess: (conversation) => open(conversation.id),
                    })
                  }
                />
              );
            })}
          </ListSection>
        ) : null}
        {searching ? (
          <ListSection header={t("chatDirectSectionMessages")}>
            {!settled && messages.length === 0 ? (
              <SkeletonRow />
            ) : found.isError ? (
              <ListRow title={t("chatDirectSearchError")} accessory="none" />
            ) : messages.length === 0 ? (
              <ListRow title={t("chatDirectNoMessageMatch")} accessory="none" />
            ) : (
              messages.map((message) => {
                const conversation = byId.get(message.channelId);
                const author: string =
                  message.author?.userId === meId
                    ? t("chatDirectYou")
                    : chatUserName(message.author ?? undefined) || t("chatUnknownMember");
                return (
                  <ListRow
                    key={message.id}
                    title={conversation ? display.title(conversation) : t("chatDirectTitle")}
                    subtitle={`${author}: ${chatMessageSnippet(message, t("chatUnknownMember"), SNIPPET_MAX)}`}
                    subtitleLines={2}
                    avatar={{ name: author }}
                    value={dates.timestamp(message.createdAt) ?? undefined}
                    onPress={() => open(message.channelId, message.id)}
                  />
                );
              })
            )}
          </ListSection>
        ) : null}
        {shown.length === 0 &&
        people.length === 0 &&
        (!searching || (settled && messages.length === 0)) ? (
          <EmptyState title={t("chatDirectNoMatch")} className="mt-8" />
        ) : null}
      </>
    );
  })();

  const searchField = (
    <SearchField label={t("chatDirectSearch")} value={text} onChangeText={setText} />
  );

  // Every conversation, which can be hundreds: a FlatList renders only those on screen.
  if (!needle && all.length > 0) {
    return (
      <View className="flex-1 bg-screen">
        {header}
        <FlatList
          data={all}
          keyExtractor={(conversation) => conversation.id}
          contentInsetAdjustmentBehavior="automatic"
          keyboardShouldPersistTaps="handled"
          contentContainerClassName="pb-10 pt-3"
          ListHeaderComponent={<View className="pb-6">{searchField}</View>}
          renderItem={({ item, index }) => (
            <ListSectionRow index={index} count={all.length}>
              <ChatDirectRow
                conversation={item}
                display={display}
                meId={meId}
                unread={unread.byId.get(item.id) ?? 0}
                onPress={() => open(item.id)}
              />
            </ListSectionRow>
          )}
        />
      </View>
    );
  }

  return (
    <View className="flex-1 bg-screen">
      {header}
      <ScrollView
        contentInsetAdjustmentBehavior="automatic"
        keyboardShouldPersistTaps="handled"
        contentContainerClassName="gap-6 pb-10 pt-3"
      >
        {searchField}
        {body}
      </ScrollView>
    </View>
  );
}
