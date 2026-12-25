"use client";

import { useEffect, useMemo, type MouseEvent } from "react";
import { useTranslations } from "next-intl";
import { useFormContext } from "react-hook-form";
import { toast } from "sonner";
import { AlertTriangle } from "lucide-react";
import { isApiError } from "@oba/shared/api/axios";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { FormGrid, ObaForm } from "@oba/shared/features/form";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button, buttonVariants } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { SelectField, TextField } from "@/components/ui/form-fields";
import { InlineAlert } from "@/components/ui/inline-alert";
import { getDisplayName } from "@/components/ui/user-avatar";
import {
  useCreateChatChannel,
  useDeleteChatChannel,
  useUpdateChatChannel,
} from "../hooks/use-chat-channels";
import { useChatOrganizationId } from "../hooks/use-chat-messages";
import {
  CHAT_CHANNEL_NAME_MAX,
  CHAT_ERROR_CODES,
  ChatChannelPurpose,
  ChatChannelType,
  chatChannelCreateRequestSchema,
  isChatChannelDialogErrorCode,
  type ChatChannelCreateRequest,
  type ChatChannelDialogErrorCode,
  type ChatChannelResponse,
  type ChatMemberResponse,
} from "../schemas";

/**
 * The text of each refusal of `CHAT_CHANNEL_DIALOG_ERROR_CODES`, by key under
 * `chat.channels.errors`. Keyed by the code type, so the map holds exactly
 * the codes the channel mutations leave to the dialogs.
 */
const CHANNEL_ERROR_KEYS: Record<ChatChannelDialogErrorCode, string> = {
  [CHAT_ERROR_CODES.channelPurposeTaken]: "purposeTaken",
  [CHAT_ERROR_CODES.channelNotFound]: "notFound",
  // The organization-level refusal of a reader who is no longer OWNER or ADMIN.
  ORG_SEC_003: "notAllowed",
};

/** True for an OWNER or ADMIN of the chat's organization, who create, change and delete channels. */
export function useCanManageChatChannels(): boolean {
  const orgId = useChatOrganizationId();
  const { data: meResponse } = useGetMe();
  const role = meResponse?.data?.organizations?.find(
    (organization) => organization.id === orgId
  )?.role;
  return role === "OWNER" || role === "ADMIN";
}

/** The `chat.channels.errors` key of a refused channel write; null for any other failure, which the mutation toasts with the server's text. */
export function chatChannelErrorKey(error: Error | null): string | null {
  if (!isApiError(error) || !error.code || !isChatChannelDialogErrorCode(error.code)) return null;
  return CHANNEL_ERROR_KEYS[error.code];
}

/** The translated refusal of a failed channel write, shown next to the form that sent it. */
export function ChatChannelWriteError({ error }: { error: Error | null }) {
  const t = useTranslations("chat.channels.errors");
  const key = chatChannelErrorKey(error);
  if (!key) return null;
  return <InlineAlert variant="danger" icon={<AlertTriangle />} description={t(key)} />;
}

export function memberDisplayName(member: ChatMemberResponse): string {
  return getDisplayName({
    firstName: member.firstName ?? undefined,
    lastName: member.lastName ?? undefined,
    email: member.email ?? undefined,
  });
}

// ── Create and change ───────────────────────────────────────────────

interface ChatChannelDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** The channel to change; undefined creates a channel. */
  channel?: ChatChannelResponse;
  /** Called with the new channel after a create, to open it. */
  onCreated?: (channel: ChatChannelResponse) => void;
}

/**
 * Creates a channel or changes one (OWNER and ADMIN): its name, and on create
 * its type, which never changes after. Every channel is public: its readers
 * are its space's. Every channel Chat creates or changes has the GENERAL
 * purpose: the daily updates and pull requests channels are Kazan's.
 */
export function ChatChannelDialog({
  open,
  onOpenChange,
  channel,
  onCreated,
}: ChatChannelDialogProps) {
  const t = useTranslations("chat.channels");
  const tCommon = useTranslations("common");
  const createChannel = useCreateChatChannel();
  const updateChannel = useUpdateChatChannel();
  const mutation = channel ? updateChannel : createChannel;
  const isPending = mutation.isPending;
  const { reset: resetCreate } = createChannel;
  const { reset: resetUpdate } = updateChannel;

  // A dialog opened again starts without the refusal of its last attempt.
  useEffect(() => {
    if (!open) return;
    resetCreate();
    resetUpdate();
  }, [open, resetCreate, resetUpdate]);

  const defaultValues = useMemo<ChatChannelCreateRequest>(
    () => ({
      name: channel?.name ?? "",
      type: channel?.type ?? ChatChannelType.TEXT,
      purpose: ChatChannelPurpose.GENERAL,
    }),
    // Taken when the dialog opens: a refetch of the channel while it is open must not wipe the admin's edits.
    // eslint-disable-next-line react-hooks/exhaustive-deps -- reason: the snapshot is keyed by the channel and the opening, not by its fields
    [channel?.id, open]
  );

  const close = () => {
    if (!isPending) onOpenChange(false);
  };

  const submit = (values: ChatChannelCreateRequest) => {
    const request = { name: values.name.trim(), purpose: values.purpose };
    if (channel) {
      updateChannel.mutate(
        { channelId: channel.id, data: request },
        {
          onSuccess: () => {
            toast.success(t("updated"));
            onOpenChange(false);
          },
        }
      );
      return;
    }
    createChannel.mutate({ ...request, type: values.type }, {
      onSuccess: (created) => {
        toast.success(t("created"));
        onOpenChange(false);
        onCreated?.(created);
      },
    });
  };

  return (
    <Dialog open={open} onOpenChange={(next) => (next ? onOpenChange(true) : close())}>
      <DialogContent className="sm:max-w-[500px]">
        <ObaForm
          schema={chatChannelCreateRequestSchema}
          onSubmit={submit}
          defaultValues={defaultValues}
          className="space-y-0"
        >
          <DialogHeader>
            <DialogTitle>{channel ? t("dialog.changeTitle") : t("dialog.createTitle")}</DialogTitle>
            <DialogDescription>
              {channel ? t("dialog.changeDescription") : t("dialog.createDescription")}
            </DialogDescription>
          </DialogHeader>

          <ChannelFormFields
            channel={channel}
            isPending={isPending}
            error={mutation.error}
          />

          <DialogFooter>
            <Button type="button" variant="ghost" onClick={close} disabled={isPending}>
              {tCommon("cancel")}
            </Button>
            <ChannelSubmitButton isPending={isPending} isChange={!!channel} />
          </DialogFooter>
        </ObaForm>
      </DialogContent>
    </Dialog>
  );
}

function ChannelSubmitButton({ isPending, isChange }: { isPending: boolean; isChange: boolean }) {
  const t = useTranslations("chat.channels.dialog");
  return (
    <Button type="submit" disabled={isPending}>
      {isPending ? t("saving") : isChange ? t("save") : t("create")}
    </Button>
  );
}

function ChannelFormFields({
  channel,
  isPending,
  error,
}: {
  channel: ChatChannelResponse | undefined;
  isPending: boolean;
  error: Error | null;
}) {
  const t = useTranslations("chat.channels.dialog");
  const { control } = useFormContext<ChatChannelCreateRequest>();

  return (
    <FormGrid className="py-6 md:grid-cols-1">
      <TextField
        name="name"
        label={t("name")}
        placeholder={t("namePlaceholder")}
        control={control}
        maxLength={CHAT_CHANNEL_NAME_MAX}
        required
        disabled={isPending}
      />
      {!channel && (
        <SelectField
          name="type"
          label={t("type")}
          control={control}
          required
          disabled={isPending}
          options={[
            { value: ChatChannelType.TEXT, label: t("typeText") },
            { value: ChatChannelType.VOICE, label: t("typeVoice") },
          ]}
        />
      )}
      <ChatChannelWriteError error={error} />
    </FormGrid>
  );
}

// ── Delete ──────────────────────────────────────────────────────

interface ChatChannelConfirmProps {
  /** The channel; null keeps the dialog closed. */
  channel: ChatChannelResponse | null;
  onClose: () => void;
  /** Called right before the request, so an open view of the channel expects its 404. */
  onRemoving?: (channelId: string) => void;
  /** Called when that request fails: the channel stays, and a later loss of it is unexpected again. */
  onRemoveFailed?: (channelId: string) => void;
}

/** Confirms deleting a channel for everyone (OWNER and ADMIN); its content is hidden, not erased. */
export function ChatChannelDeleteDialog({ channel, onClose, onRemoving, onRemoveFailed }: ChatChannelConfirmProps) {
  const t = useTranslations("chat.channels");
  const deleteChannel = useDeleteChatChannel();
  const { reset } = deleteChannel;
  useEffect(() => reset(), [channel, reset]);

  const confirm = (event: MouseEvent) => {
    // Kept open until the server answers, so a failure stays in view.
    event.preventDefault();
    if (!channel) return;
    onRemoving?.(channel.id);
    deleteChannel.mutate(channel.id, {
      onSuccess: () => {
        toast.success(t("deleted", { name: channel.name }));
        onClose();
      },
      // The hook shows the failure; the dialog stays open with it.
      onError: () => onRemoveFailed?.(channel.id),
    });
  };

  return (
    <AlertDialog
      open={!!channel}
      onOpenChange={(open) => !open && !deleteChannel.isPending && onClose()}
    >
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{t("delete.title", { name: channel?.name ?? "" })}</AlertDialogTitle>
          <AlertDialogDescription>
            {t("delete.description")}
          </AlertDialogDescription>
        </AlertDialogHeader>
        <ChatChannelWriteError error={deleteChannel.error} />
        <AlertDialogFooter>
          <AlertDialogCancel disabled={deleteChannel.isPending}>
            {t("delete.cancel")}
          </AlertDialogCancel>
          <AlertDialogAction
            className={buttonVariants({ variant: "destructive" })}
            disabled={deleteChannel.isPending}
            onClick={confirm}
          >
            {t("delete.confirm")}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
