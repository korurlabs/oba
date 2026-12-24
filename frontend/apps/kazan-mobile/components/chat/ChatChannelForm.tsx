import * as React from "react";
import { View } from "react-native";

import {
  chatChannelPurposeChoices,
  type ChatChannelDraft,
} from "@/components/chat/chatChannelMenuModel";
import { useSheet } from "@/components/kazan/BottomSheet";
import { ListRow, ListSection } from "@/components/kazan/List";
import { Text } from "@/components/ui/text";
import { TextField } from "@/components/ui/text-field";
import { useChatChannels, useChatSpaces } from "@/hooks/queries/chat";
import { useTranslation, type TranslationKey } from "@/i18n";
import {
  CHAT_CHANNEL_NAME_MAX,
  ChatChannelPurpose,
  type ChatChannelResponse,
  type ChatSpace,
} from "@/lib/schemas/chat";

const PURPOSE_LABELS: Record<ChatChannelPurpose, TranslationKey> = {
  GENERAL: "chatNewChannelPurposeGeneral",
  DAILY_UPDATES: "chatNewChannelPurposeDailyUpdates",
  PULL_REQUESTS: "chatNewChannelPurposePullRequests",
};

export interface ChatChannelFormProps {
  draft: ChatChannelDraft;
  onChange: (draft: ChatChannelDraft) => void;
  /** The channel being changed; undefined while a channel is created. */
  channel?: ChatChannelResponse;
  /** A refusal of the last save, shown under the purpose list. */
  formError: string | null;
  /** The server's validation messages, shown under the field each one names. */
  fieldErrors: Record<string, string>;
  nameTooLong: boolean;
  /** The save went through: the sheet closes. */
  done: boolean;
}

/**
 * The fields of a channel (owners and admins): a name, its purpose, and for
 * a general channel its space and group. Daily updates and pull requests
 * each go to one channel, so a purpose another channel holds is offered
 * disabled, and a change offers only the purposes the server accepts for the
 * channel. Managing spaces and groups stays on the web.
 */
export function ChatChannelForm({
  draft,
  onChange,
  channel,
  formError,
  fieldErrors,
  nameTooLong,
  done,
}: ChatChannelFormProps) {
  const { t } = useTranslation();
  const { dismiss } = useSheet();
  const channels: ChatChannelResponse[] | undefined = useChatChannels().data;
  const spaces: ChatSpace[] = useChatSpaces().data ?? [];
  // A null space is the organization's first, where the server puts the channel. A space that was
  // deleted meanwhile matches none, so the form shows no choice until the user picks another.
  const space: ChatSpace | undefined =
    draft.spaceId === null ? spaces[0] : spaces.find((candidate) => candidate.id === draft.spaceId);
  const purposeError: string | null = formError ?? fieldErrors.purpose ?? null;

  React.useEffect(() => {
    if (done) dismiss();
  }, [done, dismiss]);

  // The channel that holds a purpose keeps it selectable.
  const holderOf = (purpose: ChatChannelPurpose): ChatChannelResponse | undefined =>
    purpose === ChatChannelPurpose.GENERAL
      ? undefined
      : channels?.find((other) => other.purpose === purpose && other.id !== channel?.id);

  return (
    <View className="gap-2 pb-6 pt-2">
      {channel ? (
        <Text variant="footnote" className="px-4 text-muted-foreground">
          {t("chatChannelChangeDescription")}
        </Text>
      ) : null}
      <View className="px-4">
        <TextField
          label={t("chatNewChannelName")}
          value={draft.name}
          onChangeText={(name: string) => onChange({ ...draft, name })}
          placeholder={t("chatNewChannelNamePlaceholder")}
          error={
            nameTooLong
              ? t("chatNewChannelNameTooLong", { max: CHAT_CHANNEL_NAME_MAX })
              : (fieldErrors.name ?? null)
          }
          autoCapitalize="none"
          autoCorrect={false}
          autoFocus={!channel}
          returnKeyType="done"
        />
      </View>
      <ListSection header={t("chatNewChannelPurpose")} footer={t("chatNewChannelPurposeInfo")}>
        {chatChannelPurposeChoices(channel).map((purpose) => {
          const holder: ChatChannelResponse | undefined = holderOf(purpose);
          return (
            <ListRow
              key={purpose}
              title={t(PURPOSE_LABELS[purpose])}
              subtitle={
                holder ? t("chatNewChannelPurposeHeldBy", { channel: holder.name }) : undefined
              }
              accessory="radio"
              checked={draft.purpose === purpose}
              disabled={!!holder}
              onPress={holder ? undefined : () => onChange({ ...draft, purpose })}
            />
          );
        })}
      </ListSection>
      {purposeError ? (
        <Text variant="footnote" accessibilityRole="alert" className="px-4 text-destructive">
          {purposeError}
        </Text>
      ) : null}
      {draft.purpose === ChatChannelPurpose.GENERAL && spaces.length > 0 ? (
        <>
          <ListSection header={t("chatChannelSpace")}>
            {spaces.map((candidate) => (
              <ListRow
                key={candidate.id}
                title={candidate.name}
                accessory="radio"
                checked={candidate.id === space?.id}
                // Groups belong to one space, so another space starts above its groups.
                onPress={() => onChange({ ...draft, spaceId: candidate.id, spaceGroupId: null })}
              />
            ))}
          </ListSection>
          {space ? (
            <ListSection header={t("chatChannelGroup")} error={fieldErrors.spaceGroupId}>
              {[null, ...space.groups].map((group) => (
                <ListRow
                  key={group?.id ?? "none"}
                  title={group?.name ?? t("chatChannelNoGroup")}
                  accessory="radio"
                  checked={(group?.id ?? null) === draft.spaceGroupId}
                  onPress={() => onChange({ ...draft, spaceGroupId: group?.id ?? null })}
                />
              ))}
            </ListSection>
          ) : null}
        </>
      ) : null}
    </View>
  );
}
