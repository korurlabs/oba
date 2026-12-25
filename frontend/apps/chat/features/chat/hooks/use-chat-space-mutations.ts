"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { isApiError } from "@oba/shared/api/axios";
import {
  addChatSpaceMembers,
  addChatSpaceOrganizationGroups,
  createChatSpace,
  createChatSpaceGroup,
  deleteChatSpace,
  deleteChatSpaceGroup,
  listChatOrganizationGroups,
  listChatSpaces,
  removeChatSpaceMember,
  removeChatSpaceOrganizationGroup,
  renameChatSpace,
  renameChatSpaceGroup,
  requireChatData,
  updateChatSpaceLayout,
} from "../api";
import { chatSpaceGroupChanges } from "../lib/chat-space-form";
import {
  CHAT_ERROR_CODES,
  CHAT_SPACE_MAX_GROUPS,
  type ChatSpaceCreateRequest,
  type ChatSpaceForm,
  type ChatSpaceGroup,
  type ChatSpaceLayoutRequest,
  type ChatSpaceResponse,
} from "../schemas";
import { CHAT_KEYS } from "./query-keys";
import { useChatOrganizationId } from "./use-chat-messages";

// Space writes are sent from the space and group dialogs, which confirm a
// success themselves; a failure is toasted here with the server's message.
// Every write changes what the rail and the channel column show, so both
// lists and the member lists are refetched.

function toastError(error: Error): void {
  toast.error(error.message);
}

function useInvalidateSpaces() {
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  return async () => {
    if (!orgId) return;
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: CHAT_KEYS.spaces(orgId) }),
      queryClient.invalidateQueries({ queryKey: CHAT_KEYS.channels(orgId) }),
      queryClient.invalidateQueries({ queryKey: CHAT_KEYS.unread(orgId) }),
      queryClient.invalidateQueries({ queryKey: CHAT_KEYS.membersAll(orgId) }),
    ]);
  };
}

/** The organization's groups with their member counts, for the space dialog (OWNER and ADMIN). */
export function useChatOrganizationGroups(enabled: boolean) {
  const orgId = useChatOrganizationId();
  return useQuery({
    queryKey: CHAT_KEYS.organizationGroups(orgId ?? ""),
    queryFn: async () => requireChatData(await listChatOrganizationGroups(orgId ?? "")),
    enabled: !!orgId && enabled,
  });
}

export function useCreateChatSpace() {
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: async (data: ChatSpaceCreateRequest) => requireChatData(await createChatSpace(data)),
    onSuccess: invalidate,
    onError: toastError,
  });
}

/** The name of a space or space group and the version it was read with. */
export type ChatNameState = Pick<ChatSpaceGroup, "name" | "version">;

/** Someone else changed the space or group first, so the new name was not saved. */
export class ChatNameChangedError extends Error {
  constructor(readonly current: ChatNameState) {
    super("The chat space or group was changed by someone else.");
  }
}

/** A change by someone else is shown by the open dialog: a toast could cover its save button. */
function toastUnlessChanged(error: Error): void {
  if (!(error instanceof ChatNameChangedError)) toastError(error);
}

export interface ChatSpaceSaveVariables {
  /** The space as it is now, against which the group changes are taken. */
  space: ChatSpaceResponse;
  values: ChatSpaceForm;
  /** The name the reader last saw and its version, against which a rename is taken. */
  seen: ChatNameState;
  /** Called with the name and version to save against next, after a rename and after a refused one. */
  onSeen: (space: ChatNameState) => void;
  /** Called with the people the server added, so a save after a failure does not add someone again who was removed since. */
  onPeopleAdded: (userIds: readonly string[]) => void;
  /** The organization groups the dialog opened with; only these can be unassigned. */
  openedGroupIds: readonly string[];
  /** Called with those groups after each change that was saved, so a save after a failure goes on from there. */
  onOpenedGroups: (groupIds: readonly string[]) => void;
}

/** Renames the space when the reader changed its name; a rename on an outdated version loads the space again. */
async function saveSpaceName({ space, values, seen, onSeen }: ChatSpaceSaveVariables): Promise<void> {
  const name = values.name.trim();
  if (name === seen.name) return;
  try {
    onSeen(requireChatData(await renameChatSpace(space.id, { name, version: seen.version })));
  } catch (error) {
    if (!isApiError(error) || error.code !== CHAT_ERROR_CODES.spaceOutdated) throw error;
    const current = requireChatData(await listChatSpaces()).find((candidate) => candidate.id === space.id);
    if (!current) throw error;
    onSeen(current);
    throw new ChatNameChangedError(current);
  }
}

/**
 * The calls of a space save, in order; only what changed is sent. A group
 * that someone else assigned or unassigned while the dialog was open stays
 * as it is.
 *
 * New groups are assigned before removed ones are unassigned, so that people
 * in both never lose the space in between. Only when that would pass the
 * server's limit are the removed ones unassigned first: people who read the
 * space through those alone lose it a moment earlier. If the assignment then
 * fails, the removals stay, and the next save sends only what is missing.
 */
export async function saveChatSpace(variables: ChatSpaceSaveVariables): Promise<void> {
  const { space, values, onPeopleAdded, openedGroupIds, onOpenedGroups } = variables;
  await saveSpaceName(variables);
  if (values.memberIds.length > 0) {
    await addChatSpaceMembers(space.id, { userIds: values.memberIds });
    onPeopleAdded(values.memberIds);
  }
  const groups = chatSpaceGroupChanges(
    space.organizationGroups.map((group) => group.id),
    values.groupIds,
    openedGroupIds,
  );
  let opened = openedGroupIds;
  const assign = async () => {
    if (groups.add.length === 0) return;
    await addChatSpaceOrganizationGroups(space.id, { groupIds: groups.add });
    opened = [...opened, ...groups.add];
    onOpenedGroups(opened);
  };
  const removeFirst = space.organizationGroups.length + groups.add.length > CHAT_SPACE_MAX_GROUPS;
  if (!removeFirst) await assign();
  for (const groupId of groups.remove) {
    await removeChatSpaceOrganizationGroup(space.id, groupId);
    opened = opened.filter((id) => id !== groupId);
    onOpenedGroups(opened);
  }
  if (removeFirst) await assign();
}

/**
 * Saves the space dialog: the name, the people added and the organization
 * groups assigned and unassigned, one call each, as the server takes them.
 * A failure stops the remaining calls; the lists are refetched either way,
 * so the dialog never shows a half-saved space as unsaved.
 */
export function useSaveChatSpace() {
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: saveChatSpace,
    onSettled: invalidate,
    onError: toastUnlessChanged,
  });
}

/** Deletes an empty space (409 while a channel is in it). Its member list is dropped, because a read of it is 404 from now on. */
export function useDeleteChatSpace() {
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: async (spaceId: string) => deleteChatSpace(spaceId),
    onSuccess: (_: void, spaceId: string) => {
      if (orgId) queryClient.removeQueries({ queryKey: CHAT_KEYS.spaceMembers(orgId, spaceId) });
      // Not awaited: the settings close and name the deleted space before the new list takes it from under them.
      void invalidate();
    },
    onError: toastError,
  });
}

/** Removes a person named on a space; they keep reading it while a group of theirs is assigned. */
export function useRemoveChatSpaceMember() {
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: async ({ spaceId, userId }: { spaceId: string; userId: string }) => removeChatSpaceMember(spaceId, userId),
    onSuccess: invalidate,
    onError: toastError,
  });
}

export interface ChatSpaceGroupSaveVariables {
  /** The space a new group goes into, last. */
  spaceId: string;
  /** The group to rename, with the version the admin saw; undefined creates one. */
  group?: Pick<ChatSpaceGroup, "id" | "version">;
  name: string;
}

/** Creates a space group or renames one; a rename on an outdated version loads the group again and tells its name. */
export async function saveChatSpaceGroup({ spaceId, group, name }: ChatSpaceGroupSaveVariables): Promise<ChatSpaceResponse> {
  const trimmed = name.trim();
  if (!group) return requireChatData(await createChatSpaceGroup(spaceId, { name: trimmed }));
  try {
    return requireChatData(await renameChatSpaceGroup(group.id, { name: trimmed, version: group.version }));
  } catch (error) {
    if (!isApiError(error) || error.code !== CHAT_ERROR_CODES.spaceGroupOutdated) throw error;
    const groups = requireChatData(await listChatSpaces()).flatMap((space) => space.groups);
    const current = groups.find((candidate) => candidate.id === group.id);
    if (!current) throw error;
    throw new ChatNameChangedError(current);
  }
}

/** Creates a space group or renames one; the lists are refetched after a refusal too, which may tell a newer state. */
export function useSaveChatSpaceGroup() {
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: saveChatSpaceGroup,
    onSettled: invalidate,
    onError: toastUnlessChanged,
  });
}

/** Deletes a space group; its channels move to the top of the space. */
export function useDeleteChatSpaceGroup() {
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: async (spaceGroupId: string) => deleteChatSpaceGroup(spaceGroupId),
    onSuccess: invalidate,
    onError: toastError,
  });
}

export interface ChatSpaceLayoutVariables {
  spaceId: string;
  layout: ChatSpaceLayoutRequest;
}

/** The refusals of a layout made from an old copy of the space: a channel, a group or the list of them changed. */
const OUTDATED_LAYOUT_CODES: ReadonlySet<string | undefined> = new Set([
  CHAT_ERROR_CODES.spaceLayoutIncomplete,
  CHAT_ERROR_CODES.spaceOutdated,
]);

export function isChatLayoutOutdated(error: Error): boolean {
  return isApiError(error) && OUTDATED_LAYOUT_CODES.has(error.code);
}

/**
 * Saves a dragged layout of a space. The refetch after every save, also a
 * refused one, shows the layout the server holds and brings the versions the
 * next move sends; a move made from an old copy is told in the reader's
 * language, because the column then jumps back.
 */
export function useUpdateChatSpaceLayout() {
  const t = useTranslations("chat.spaces.layout");
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: async ({ spaceId, layout }: ChatSpaceLayoutVariables) =>
      requireChatData(await updateChatSpaceLayout(spaceId, layout)),
    onSettled: invalidate,
    onError: (error) => (isChatLayoutOutdated(error) ? toast.error(t("changed")) : toastError(error)),
  });
}
