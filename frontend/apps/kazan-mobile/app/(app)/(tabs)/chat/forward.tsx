import { useLocalSearchParams, useRouter } from "expo-router";
import { Hash, Users } from "lucide-react-native";
import * as React from "react";
import { View } from "react-native";

import { chatForwardTargets, type ChatForwardTarget } from "@/components/chat/chatDirectModel";
import { useChatDirectDisplay } from "@/components/chat/useChatDirectDisplay";
import { BottomSheet } from "@/components/kazan/BottomSheet";
import { EmptyState } from "@/components/kazan/EmptyState";
import { ListRow, ListSection } from "@/components/kazan/List";
import { SearchField } from "@/components/kazan/SearchField";
import { SkeletonRow } from "@/components/ui/skeleton";
import { Text } from "@/components/ui/text";
import { toast } from "@/components/ui/toast";
import { useChatChannels, useChatMeId } from "@/hooks/queries/chat";
import { useChatDirectConversations, useForwardChatMessage } from "@/hooks/queries/chatDirect";
import { useOnlineWriteGuard } from "@/hooks/useOnlineWriteGuard";
import { useTranslation } from "@/i18n";
import { CHAT_FORWARD_MAX_TARGETS } from "@/lib/schemas/chat";

/**
 * Forwards a message (`messageId`) to up to five conversations: the reader's
 * direct messages and groups, most recent first, then the channels they are
 * in. Each gets a copy from the reader marked Forwarded, which names neither
 * the original author nor where it came from, and notifies nobody it mentions.
 */
export default function ForwardSheet() {
  const { t } = useTranslation();
  const router = useRouter();
  const params = useLocalSearchParams<{ messageId: string }>();
  const messageId: string = params.messageId ?? "";
  const meId: string | undefined = useChatMeId();
  const channels = useChatChannels();
  const conversations = useChatDirectConversations();
  const display = useChatDirectDisplay(meId);
  const forward = useForwardChatMessage();
  const online = useOnlineWriteGuard();
  const [search, setSearch] = React.useState<string>("");
  const [selected, setSelected] = React.useState<string[]>([]);

  const targets: ChatForwardTarget[] = React.useMemo(
    () => chatForwardTargets(channels.data, conversations.data, display.title),
    [channels.data, conversations.data, display]
  );
  const needle: string = search.trim().toLowerCase();
  const shown: ChatForwardTarget[] = needle
    ? targets.filter((target) => target.title.toLowerCase().includes(needle))
    : targets;
  const loading: boolean = !channels.data || !conversations.data;

  const toggle = (id: string, checked: boolean): void =>
    setSelected((current: string[]) =>
      !checked
        ? current.filter((known) => known !== id)
        : current.length >= CHAT_FORWARD_MAX_TARGETS
          ? current
          : [...current, id]
    );

  const send = (): void => {
    if (selected.length === 0 || !messageId || !online()) return;
    forward.mutate(
      { messageId, channelIds: selected },
      {
        onSuccess: () => {
          toast.success(t("chatForwardSent", { count: selected.length }));
          router.back();
        },
      }
    );
  };

  return (
    <BottomSheet
      title={t("chatForwardTitle")}
      cancelLabel={t("chatCancel")}
      confirmLabel={t("chatForwardSend")}
      onConfirm={send}
      confirmDisabled={selected.length === 0}
      confirmLoading={forward.isPending}
      scroll
    >
      <View className="gap-3 pb-6 pt-2">
        <Text variant="footnote" className="px-4 text-muted-foreground">
          {t("chatForwardDescription", { max: CHAT_FORWARD_MAX_TARGETS })}
        </Text>
        <SearchField label={t("chatForwardSearch")} value={search} onChangeText={setSearch} />
        <Text variant="caption" className="px-4 text-muted-foreground">
          {t("chatForwardSelected", { count: selected.length, max: CHAT_FORWARD_MAX_TARGETS })}
        </Text>
        {loading ? (
          <ListSection>
            {[0, 1, 2].map((index) => (
              <SkeletonRow key={index} />
            ))}
          </ListSection>
        ) : shown.length === 0 ? (
          <EmptyState title={t("chatForwardEmpty")} className="mt-6" />
        ) : (
          <ListSection header={t("chatForwardListLabel")}>
            {shown.map((target) => {
              const checked: boolean = selected.includes(target.id);
              return (
                <ListRow
                  key={target.id}
                  title={target.title}
                  icon={
                    target.kind === "channel" ? Hash : target.kind === "group" ? Users : undefined
                  }
                  avatar={target.kind === "direct" ? { name: target.title } : undefined}
                  accessory="checkbox"
                  checked={checked}
                  disabled={
                    forward.isPending || (!checked && selected.length >= CHAT_FORWARD_MAX_TARGETS)
                  }
                  onCheckedChange={(next: boolean) => toggle(target.id, next)}
                  onPress={() => toggle(target.id, !checked)}
                />
              );
            })}
          </ListSection>
        )}
      </View>
    </BottomSheet>
  );
}
