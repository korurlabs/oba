"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { createChatSpaceGroup, deleteChatSpaceGroup, renameChatSpaceGroup, requireChatData } from "../api";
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
