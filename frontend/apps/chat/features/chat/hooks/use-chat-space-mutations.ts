"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { isApiError } from "@oba/shared/api/axios";
import {
  createChatSpaceGroup,
  deleteChatSpaceGroup,
  listChatSpaces,
  renameChatSpaceGroup,
  requireChatData,
} from "../api";
import { CHAT_ERROR_CODES, type ChatSpaceGroup, type ChatSpaceResponse } from "../schemas";
import { CHAT_KEYS } from "./query-keys";
import { useChatOrganizationId } from "./use-chat-messages";

// Space writes are sent from their dialogs, which confirm a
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
