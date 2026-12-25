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
import type { ChatSpaceCreateRequest, ChatSpaceForm, ChatSpaceLayoutRequest, ChatSpaceResponse } from "../schemas";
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

/** Someone else changed the space first, so the new name was not saved. */
export class ChatSpaceChangedError extends Error {
  constructor(readonly spaceName: string) {
    super("The chat space was changed by someone else.");
  }
}

export type ChatSpaceNameState = Pick<ChatSpaceResponse, "name" | "version">;

export interface ChatSpaceSaveVariables {
  /** The space as it is now, against which the group changes are taken. */
  space: ChatSpaceResponse;
  values: ChatSpaceForm;
  /** The name the reader last saw and its version, against which a rename is taken. */
  seen: ChatSpaceNameState;
  /** Called with the name and version to save against next, after a rename and after a refused one. */
  onSeen: (space: ChatSpaceNameState) => void;
  /** The organization groups the dialog opened with; only these can be unassigned. */
  openedGroupIds: readonly string[];
}

/** Renames the space when the reader changed its name; a rename on an outdated version loads the space again. */
async function saveSpaceName({ space, values, seen, onSeen }: ChatSpaceSaveVariables): Promise<void> {
  const name = values.name.trim();
  if (name === seen.name) return;
  try {
    onSeen(requireChatData(await renameChatSpace(space.id, { name, version: seen.version })));
  } catch (error) {
    if (!isApiError(error) || error.status !== 409) throw error;
    const current = requireChatData(await listChatSpaces()).find((candidate) => candidate.id === space.id);
    if (!current) throw error;
    onSeen(current);
    throw new ChatSpaceChangedError(current.name);
  }
}

/**
 * The calls of a space save, in order; only what changed is sent. A group
 * that someone else assigned or unassigned while the dialog was open stays
 * as it is.
 */
export async function saveChatSpace(variables: ChatSpaceSaveVariables): Promise<void> {
  const { space, values, openedGroupIds } = variables;
  await saveSpaceName(variables);
  if (values.memberIds.length > 0) await addChatSpaceMembers(space.id, { userIds: values.memberIds });
  const groups = chatSpaceGroupChanges(
    space.organizationGroups.map((group) => group.id),
    values.groupIds,
    openedGroupIds,
  );
  if (groups.add.length > 0) await addChatSpaceOrganizationGroups(space.id, { groupIds: groups.add });
  for (const groupId of groups.remove) await removeChatSpaceOrganizationGroup(space.id, groupId);
}

/**
 * Saves the space dialog: the name, the people added and the organization
 * groups assigned and unassigned, one call each, as the server takes them.
 * A failure stops the remaining calls; the lists are refetched either way,
 * so the dialog never shows a half-saved space as unsaved.
 */
export function useSaveChatSpace() {
  const t = useTranslations("chat.spaces.dialog");
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: saveChatSpace,
    onSettled: invalidate,
    onError: (error) =>
      error instanceof ChatSpaceChangedError
        ? toast.error(t("changedElsewhere", { name: error.spaceName }))
        : toastError(error),
  });
}

/** Deletes an empty space (409 while a channel is in it). */
export function useDeleteChatSpace() {
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: async (spaceId: string) => deleteChatSpace(spaceId),
    onSuccess: invalidate,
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
  /** The group to rename; undefined creates one. */
  spaceGroupId?: string;
  name: string;
}

/** Creates a space group or renames one. */
export function useSaveChatSpaceGroup() {
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: async ({ spaceId, spaceGroupId, name }: ChatSpaceGroupSaveVariables) => {
      const data = { name: name.trim() };
      return requireChatData(
        spaceGroupId ? await renameChatSpaceGroup(spaceGroupId, data) : await createChatSpaceGroup(spaceId, data),
      );
    },
    onSuccess: invalidate,
    onError: toastError,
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

/**
 * Saves a dragged layout of a space. A stale layout (409, someone else
 * changed the space first) is toasted like any failure, and the refetch
 * after every save shows the layout the server holds.
 */
export function useUpdateChatSpaceLayout() {
  const invalidate = useInvalidateSpaces();
  return useMutation({
    mutationFn: async ({ spaceId, layout }: ChatSpaceLayoutVariables) =>
      requireChatData(await updateChatSpaceLayout(spaceId, layout)),
    onSettled: invalidate,
    onError: toastError,
  });
}
