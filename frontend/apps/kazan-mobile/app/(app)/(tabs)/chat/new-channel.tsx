import { useLocalSearchParams } from "expo-router";
import * as React from "react";

import { ChatChannelForm } from "@/components/chat/ChatChannelForm";
import type { ChatChannelDraft } from "@/components/chat/chatChannelMenuModel";
import { requestChatScreen } from "@/components/chat/chatScreenRequests";
import { BottomSheet } from "@/components/kazan/BottomSheet";
import { toast } from "@/components/ui/toast";
import { chatChannelErrorMessage, useCreateChatChannel } from "@/hooks/queries/chatMutations";
import { useTranslation } from "@/i18n";
import { isApiError, isValidationError } from "@/lib/api";
import {
  CHAT_CHANNEL_NAME_MAX,
  CHAT_ERROR_CODES,
  ChatChannelPurpose,
  type ChatChannelResponse,
} from "@/lib/schemas/chat";

const EMPTY_DRAFT: ChatChannelDraft = {
  name: "",
  purpose: ChatChannelPurpose.GENERAL,
  spaceId: null,
  spaceGroupId: null,
};

/**
 * Creates a channel (owners and admins): a name, its purpose, and for a
 * general channel its space and group. Daily updates and pull requests each
 * go to one channel, so a purpose another channel holds is offered disabled.
 * The new channel opens in place of the one the sheet was opened from.
 */
export default function NewChannelSheet() {
  const { t } = useTranslation();
  const params = useLocalSearchParams<{ channelId: string }>();
  const fromChannelId: string = params.channelId ?? "";
  const [draft, setDraft] = React.useState<ChatChannelDraft>(EMPTY_DRAFT);
  // Another channel took the purpose meanwhile; the form says so under the purpose list.
  const [purposeTaken, setPurposeTaken] = React.useState<boolean>(false);
  // The server's validation message of each request field, keyed by its name.
  const [fieldErrors, setFieldErrors] = React.useState<Record<string, string>>({});
  const [created, setCreated] = React.useState<boolean>(false);
  const { mutate: createChannel, isPending } = useCreateChatChannel();

  const name: string = draft.name.trim();
  const nameTooLong: boolean = name.length > CHAT_CHANNEL_NAME_MAX;
  // Only a general channel belongs to a space.
  const general: boolean = draft.purpose === ChatChannelPurpose.GENERAL;

  const submit = (): void => {
    if (!name || nameTooLong) return;
    setPurposeTaken(false);
    setFieldErrors({});
    createChannel(
      {
        name,
        purpose: draft.purpose,
        spaceId: general ? draft.spaceId : null,
        spaceGroupId: general ? draft.spaceGroupId : null,
      },
      {
        onSuccess: (channel: ChatChannelResponse) => {
          if (fromChannelId) {
            requestChatScreen({
              kind: "switch",
              channelId: fromChannelId,
              toChannelId: channel.id,
            });
          }
          setCreated(true);
        },
        onError: (error: Error) => {
          if (isApiError(error, CHAT_ERROR_CODES.channelPurposeTaken)) {
            setPurposeTaken(true);
          } else if (isValidationError(error)) {
            setFieldErrors(error.fieldErrors);
          } else {
            toast.error(chatChannelErrorMessage(error));
          }
        },
      }
    );
  };

  return (
    <BottomSheet
      title={t("chatNewChannel")}
      cancelLabel={t("chatCancel")}
      confirmLabel={t("chatCreate")}
      onConfirm={submit}
      confirmDisabled={!name || nameTooLong}
      confirmLoading={isPending}
      dirty={!created && draft.name.trim() !== ""}
      scroll
    >
      <ChatChannelForm
        draft={draft}
        onChange={(next: ChatChannelDraft) => {
          setDraft(next);
          setPurposeTaken(false);
          setFieldErrors({});
        }}
        formError={purposeTaken ? t("chatNewChannelPurposeTaken") : null}
        fieldErrors={fieldErrors}
        nameTooLong={nameTooLong}
        done={created}
      />
    </BottomSheet>
  );
}
