"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { useTranslations } from "next-intl";
import { useFormContext, type UseFormReturn } from "react-hook-form";
import { toast } from "sonner";
import { X } from "lucide-react";
import { FormGrid, ObaForm } from "@oba/shared/features/form";
import { SelectField as MultiSelectField } from "@oba/shared/features/form/components";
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
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { useChatChannels } from "../hooks/use-chat-channels";
import { useChatMeId, useChatMembers } from "../hooks/use-chat-messages";
import {
  useChatOrganizationGroups,
  useCreateChatSpace,
  useSaveChatSpace,
  ChatNameChangedError,
  type ChatNameState,
} from "../hooks/use-chat-space-mutations";
import { useChatSpaceMembers } from "../hooks/use-chat-spaces";
import { chatSpaceHasChannels } from "../lib/chat-space-form";
import { CHAT_SPACE_NAME_MAX, chatSpaceFormSchema, type ChatSpaceForm, type ChatSpaceResponse } from "../schemas";
import { memberDisplayName } from "./chat-channel-dialog";
import { ChatSpaceDeleteDialog } from "./chat-space-delete-dialog";
import { ChatSpaceNamedPeople } from "./chat-space-named-people";

interface ChatSpaceDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** The space to change; undefined creates a space. */
  space?: ChatSpaceResponse;
  /** Called with the new space after a create, to show it. */
  onCreated?: (space: ChatSpaceResponse) => void;
}

/** Takes people out of the ones to add; every other edit stays. */
function dropPeopleToAdd(form: Pick<UseFormReturn<ChatSpaceForm>, "getValues" | "setValue">, userIds: readonly string[]) {
  const left = form.getValues("memberIds").filter((userId) => !userIds.includes(userId));
  form.setValue("memberIds", left, { shouldDirty: true, shouldValidate: true });
}

/**
 * Creates a space or changes one (OWNER and ADMIN). Its readers are the
 * people named on it and the members of its organization groups: people are
 * added and removed here, groups are assigned and unassigned. A space is
 * deleted only once it holds no channel, as the server requires, and after a confirmation.
 */
export function ChatSpaceDialog({ open, onOpenChange, space, onCreated }: ChatSpaceDialogProps) {
  const t = useTranslations("chat.spaces.dialog");
  const tChannel = useTranslations("chat.channels.dialog");
  const tCommon = useTranslations("common");
  const { data: channels = [] } = useChatChannels();
  const createSpace = useCreateChatSpace();
  const saveSpace = useSaveChatSpace();
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const isPending = createSpace.isPending || saveSpace.isPending;
  const hasChannels = !!space && chatSpaceHasChannels(space.id, channels);

  const defaultValues = useMemo<ChatSpaceForm>(
    () => ({
      name: space?.name ?? "",
      memberIds: [],
      groupIds: space?.organizationGroups.map((group) => group.id) ?? [],
    }),
    // Taken when the dialog opens: a refetch of the space while it is open must not wipe the admin's edits.
    // eslint-disable-next-line react-hooks/exhaustive-deps -- reason: the snapshot is keyed by the space and the opening, not by its fields
    [space?.id, open],
  );

  // The name and version the admin works from: a refetch must not renew them, or a save would undo another admin's rename.
  const seen = useRef<ChatNameState | undefined>(space);
  // The organization groups the admin works from, renewed by each group change this dialog saved.
  const openedGroupIds = useRef<readonly string[]>(defaultValues.groupIds);
  const { error: saveError, reset: resetSave } = saveSpace;
  useEffect(() => {
    seen.current = space;
    openedGroupIds.current = defaultValues.groupIds;
    resetSave();
    // eslint-disable-next-line react-hooks/exhaustive-deps -- reason: the same snapshot as the default values
  }, [space?.id, open]);

  const close = () => {
    if (!isPending) onOpenChange(false);
  };

  const submit = (values: ChatSpaceForm, form: UseFormReturn<ChatSpaceForm>) => {
    if (space) {
      const onSeen = (next: ChatNameState) => {
        seen.current = next;
      };
      const onOpenedGroups = (groupIds: readonly string[]) => {
        openedGroupIds.current = groupIds;
      };
      saveSpace.mutate(
        {
          space,
          values,
          seen: seen.current ?? space,
          onSeen,
          onPeopleAdded: (userIds) => dropPeopleToAdd(form, userIds),
          openedGroupIds: openedGroupIds.current,
          onOpenedGroups,
        },
        {
          onSuccess: () => {
            toast.success(t("saved"));
            onOpenChange(false);
          },
        },
      );
      return;
    }
    createSpace.mutate(
      { name: values.name.trim(), memberIds: values.memberIds, groupIds: values.groupIds },
      {
        onSuccess: (created) => {
          toast.success(t("created"));
          onOpenChange(false);
          onCreated?.(created);
        },
      },
    );
  };

  return (
    <>
      <Dialog open={open} onOpenChange={(next) => (next ? onOpenChange(true) : close())}>
        <DialogContent className="sm:max-w-[520px]">
          <ObaForm schema={chatSpaceFormSchema} onSubmit={submit} defaultValues={defaultValues} className="space-y-0">
            <DialogHeader>
              <DialogTitle>{space ? t("changeTitle") : t("createTitle")}</DialogTitle>
              <DialogDescription>{t("description")}</DialogDescription>
            </DialogHeader>
            <SpaceFormFields space={space} open={open} isPending={isPending} />
            {space && hasChannels && <p className="text-muted-foreground pb-3 text-xs">{t("deleteBlocked")}</p>}
            {saveError instanceof ChatNameChangedError && (
              <p role="alert" className="text-destructive pb-3 text-xs">
                {t("changedElsewhere", { name: saveError.current.name })}
              </p>
            )}
            <DialogFooter>
              {space && (
                <Button
                  type="button"
                  variant="destructive"
                  className="sm:mr-auto"
                  onClick={() => setConfirmingDelete(true)}
                  disabled={isPending || hasChannels}
                >
                  {t("delete")}
                </Button>
              )}
              <Button type="button" variant="ghost" onClick={close} disabled={isPending}>
                {tCommon("cancel")}
              </Button>
              <Button type="submit" disabled={isPending}>
                {isPending ? tChannel("saving") : space ? tChannel("save") : tChannel("create")}
              </Button>
            </DialogFooter>
          </ObaForm>
        </DialogContent>
      </Dialog>
      {space && (
        <ChatSpaceDeleteDialog
          space={space}
          open={confirmingDelete}
          onClose={() => setConfirmingDelete(false)}
          onDeleted={() => {
            setConfirmingDelete(false);
            onOpenChange(false);
          }}
        />
      )}
    </>
  );
}

function SpaceFormFields({
  space,
  open,
  isPending,
}: {
  space: ChatSpaceResponse | undefined;
  open: boolean;
  isPending: boolean;
}) {
  const t = useTranslations("chat.spaces.dialog");
  const tAll = useTranslations();
  const tAccess = useTranslations("memberAccess");
  const { control, watch, getValues, setValue, formState } = useFormContext<ChatSpaceForm>();
  const meId = useChatMeId();
  const { data: members, isLoading: membersLoading, isError: membersLoadFailed } = useChatMembers({ enabled: open });
  const { data: readers = [], isError: readersLoadFailed } = useChatSpaceMembers(space?.id, open);
  const { data: organizationGroups = [], isError: groupsLoadFailed } = useChatOrganizationGroups(open);
  const groupIds = watch("groupIds");

  // People who read the space already, by name or through a group, are not offered again. A new
  // space names its creator by itself; an existing one offers an admin who is not on it.
  const readerIds = new Set(readers.map((reader) => reader.userId));
  const memberOptions = (members ?? [])
    .filter((member) => (!!space || member.userId !== meId) && !readerIds.has(member.userId))
    .map((member) => ({
      value: member.userId,
      label: memberDisplayName(member),
      disabled: member.chatAccess !== true,
      disabledLabel: tAccess("noChatAccess"),
    }));

  const assigned = groupIds.map(
    (id) =>
      organizationGroups.find((group) => group.id === id) ??
      // An assigned group the list has not loaded yet shows by the space's copy of its name.
      { id, name: space?.organizationGroups.find((group) => group.id === id)?.name ?? id, memberCount: null },
  );
  const offered = organizationGroups.filter((group) => !groupIds.includes(group.id));
  const setGroups = (next: string[]) => setValue("groupIds", next, { shouldDirty: true, shouldValidate: true });
  const groupsError = formState.errors.groupIds?.message;

  return (
    <FormGrid className="py-6 md:grid-cols-1">
      <TextField
        name="name"
        label={t("name")}
        placeholder={t("namePlaceholder")}
        control={control}
        maxLength={CHAT_SPACE_NAME_MAX}
        required
        disabled={isPending}
      />
      <MultiSelectField
        name="memberIds"
        label={t("people")}
        description={space ? t("peopleChangeHint") : t("peopleHint")}
        control={control}
        isMulti
        options={memberOptions}
        isLoading={membersLoading}
        placeholder={t("peoplePlaceholder")}
        searchPlaceholder={t("peopleSearch")}
        disabled={isPending}
      />
      {(membersLoadFailed || readersLoadFailed) && (
        <p role="alert" className="text-destructive text-xs">
          {t("peopleLoadError")}
        </p>
      )}
      {space && (
        <ChatSpaceNamedPeople
          space={space}
          disabled={isPending}
          // Someone else may have added a person who is still picked here; the next save must not add them again.
          onRemove={(userId) => dropPeopleToAdd({ getValues, setValue }, [userId])}
        />
      )}
      <section className="flex flex-col gap-2">
        <span className="text-sm font-medium">{t("groups")}</span>
        <Select value="" onValueChange={(id) => setGroups([...groupIds, id])} disabled={isPending || offered.length === 0}>
          <SelectTrigger aria-label={t("groupsPlaceholder")}>
            <SelectValue placeholder={t("groupsPlaceholder")} />
          </SelectTrigger>
          <SelectContent>
            {offered.map((group) => (
              <SelectItem key={group.id} value={group.id}>
                {group.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
        {groupsLoadFailed && <p className="text-destructive text-xs">{t("groupsLoadError")}</p>}
        {assigned.length === 0 ? (
          <p className="text-muted-foreground text-xs">{t("groupsEmpty")}</p>
        ) : (
          <ul className="divide-border flex max-h-40 flex-col divide-y divide-dashed overflow-y-auto">
            {assigned.map((group) => (
              <li key={group.id} className="flex h-9 shrink-0 items-center gap-2 text-sm">
                <span className="min-w-0 flex-1 truncate">{group.name}</span>
                {group.memberCount !== null && (
                  <span className="text-muted-foreground font-mono text-[11px]">
                    {t("groupMembers", { count: group.memberCount })}
                  </span>
                )}
                <Button
                  type="button"
                  variant="ghost"
                  size="icon"
                  className="size-7"
                  aria-label={t("removeGroup", { name: group.name })}
                  disabled={isPending}
                  onClick={() => setGroups(groupIds.filter((id) => id !== group.id))}
                >
                  <X className="size-3.5" />
                </Button>
              </li>
            ))}
          </ul>
        )}
        {groupsError && <p className="text-destructive text-[0.8rem] font-medium">{tAll(groupsError)}</p>}
      </section>
    </FormGrid>
  );
}
