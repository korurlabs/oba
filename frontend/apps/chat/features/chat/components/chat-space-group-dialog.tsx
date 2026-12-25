"use client";

import { useEffect, useMemo, useRef } from "react";
import { useTranslations } from "next-intl";
import { useFormContext } from "react-hook-form";
import { toast } from "sonner";
import { FormGrid, ObaForm } from "@oba/shared/features/form";
import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { TextField } from "@/components/ui/form-fields";
import { ChatNameChangedError, useDeleteChatSpaceGroup, useSaveChatSpaceGroup } from "../hooks/use-chat-space-mutations";
import { CHAT_SPACE_NAME_MAX, chatSpaceGroupFormSchema, type ChatSpaceGroup, type ChatSpaceGroupForm } from "../schemas";

interface ChatSpaceGroupDialogProps {
  /** The space a new group goes into; null keeps the dialog closed. */
  spaceId: string | null;
  /** The group to rename or delete; undefined creates one. */
  group?: ChatSpaceGroup;
  onClose: () => void;
}

/**
 * Creates a space group or renames one (OWNER and ADMIN). Deleting a group
 * keeps its channels: they move to the top of the space.
 */
export function ChatSpaceGroupDialog({ spaceId, group, onClose }: ChatSpaceGroupDialogProps) {
  const t = useTranslations("chat.spaces.groupDialog");
  const tSpace = useTranslations("chat.spaces.dialog");
  const tChannel = useTranslations("chat.channels.dialog");
  const tCommon = useTranslations("common");
  const saveGroup = useSaveChatSpaceGroup();
  const deleteGroup = useDeleteChatSpaceGroup();
  const isPending = saveGroup.isPending || deleteGroup.isPending;
  const open = spaceId !== null;

  // eslint-disable-next-line react-hooks/exhaustive-deps -- reason: the snapshot is keyed by the group and the opening, not by its fields
  const defaultValues = useMemo<ChatSpaceGroupForm>(() => ({ name: group?.name ?? "" }), [group?.id, open]);

  // The version the admin works from: a refetch must not renew it, or a save would undo another admin's rename.
  const seenVersion = useRef(group?.version);
  const { error: saveError, reset: resetSave } = saveGroup;
  useEffect(() => {
    seenVersion.current = group?.version;
    resetSave();
    // eslint-disable-next-line react-hooks/exhaustive-deps -- reason: the same snapshot as the default values
  }, [group?.id, open]);

  const close = () => {
    if (!isPending) onClose();
  };

  const submit = (values: ChatSpaceGroupForm) => {
    if (!spaceId) return;
    const target = group && { id: group.id, version: seenVersion.current ?? group.version };
    saveGroup.mutate({ spaceId, group: target, name: values.name }, {
      onSuccess: () => {
        toast.success(group ? t("saved") : t("created"));
        onClose();
      },
      // The hook shows every other failure.
      onError: (error) => {
        if (error instanceof ChatNameChangedError) seenVersion.current = error.current.version;
      },
    });
  };

  const remove = () => {
    if (!group) return;
    deleteGroup.mutate(group.id, {
      onSuccess: () => {
        toast.success(tSpace("deleted", { name: group.name }));
        onClose();
      },
    });
  };

  return (
    <Dialog open={open} onOpenChange={(next) => !next && close()}>
      <DialogContent className="sm:max-w-[440px]">
        <ObaForm schema={chatSpaceGroupFormSchema} onSubmit={submit} defaultValues={defaultValues} className="space-y-0">
          <DialogHeader>
            <DialogTitle>{group ? t("changeTitle") : t("createTitle")}</DialogTitle>
            <DialogDescription>{group ? t("deleteHint") : t("description")}</DialogDescription>
          </DialogHeader>
          <GroupNameField isPending={isPending} />
          {saveError instanceof ChatNameChangedError && (
            <p role="alert" className="text-destructive pb-3 text-xs">
              {t("changedElsewhere", { name: saveError.current.name })}
            </p>
          )}
          <DialogFooter>
            {group && (
              <Button type="button" variant="destructive" className="sm:mr-auto" onClick={remove} disabled={isPending}>
                {t("delete")}
              </Button>
            )}
            <Button type="button" variant="ghost" onClick={close} disabled={isPending}>
              {tCommon("cancel")}
            </Button>
            <Button type="submit" disabled={isPending}>
              {isPending ? tChannel("saving") : group ? tChannel("save") : tChannel("create")}
            </Button>
          </DialogFooter>
        </ObaForm>
      </DialogContent>
    </Dialog>
  );
}

function GroupNameField({ isPending }: { isPending: boolean }) {
  const t = useTranslations("chat.spaces");
  const { control } = useFormContext<ChatSpaceGroupForm>();
  return (
    <FormGrid className="py-6 md:grid-cols-1">
      <TextField
        name="name"
        label={t("dialog.name")}
        placeholder={t("groupDialog.namePlaceholder")}
        control={control}
        maxLength={CHAT_SPACE_NAME_MAX}
        required
        disabled={isPending}
      />
    </FormGrid>
  );
}
