import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useCallback, useMemo } from "react";
import type { UserMe } from "@oba/shared/features/users/schema";

import type { BoardRow } from "@/components/boards/boardModel";
import {
  PERSONAL_SIDEBAR_KEY,
  isBoardPinned,
  readSidebarPreferences,
  setBoardPin,
  withSidebarPreferences,
  type PinTarget,
  type SidebarPreferences,
} from "@/components/boards/boardPins";
import { toast } from "@/components/ui/toast";
import { updateUserPreferences, userKeys, useMe } from "@/hooks/queries/users";
import { translate } from "@/i18n";
import { useActiveOrganizationId } from "@/lib/organizationStore";

type PinVariables = { organizationKey: string; target: PinTarget; pinned: boolean };
type PinContext = { previous: UserMe | undefined };

/**
 * The signed-in user's pinned boards in the active organization, shared with
 * Kazan web through that organization's record in `userPreferences`
 * (`GET` and `PUT /users/me`), and the toggle that pins or unpins a board.
 *
 * A toggle shows at once: the cached user gets the new pin before the save.
 * The save reads the user again and pins or unpins the board in what the
 * server holds, so a pin or a preference changed on the web in the meantime
 * is kept; the saves of this app run one after another. A failed save puts
 * the cached preferences back and toasts, since the pin would otherwise look
 * saved until the next start. The user is read again afterwards.
 */
export function useBoardPins() {
  const queryClient = useQueryClient();
  const me = useMe(true);
  // Null until the stored organization is loaded at start: no record is read
  // or written before then, so a pin never lands in the wrong one.
  const organizationKey: string | null = useActiveOrganizationId();
  const sidebar: SidebarPreferences = useMemo(
    () =>
      readSidebarPreferences(
        organizationKey ? me.data?.userPreferences : undefined,
        organizationKey ?? PERSONAL_SIDEBAR_KEY
      ),
    [me.data?.userPreferences, organizationKey]
  );

  const save = useMutation<UserMe, Error, PinVariables, PinContext>({
    mutationFn: ({ organizationKey: key, target, pinned }) =>
      updateUserPreferences((current) =>
        withSidebarPreferences(
          current,
          key,
          setBoardPin(readSidebarPreferences(current, key), target, pinned)
        )
      ),
    onMutate: async ({ organizationKey: key, target, pinned }) => {
      await queryClient.cancelQueries({ queryKey: userKeys.me });
      const previous: UserMe | undefined = queryClient.getQueryData<UserMe>(userKeys.me);
      if (previous) {
        const next = setBoardPin(
          readSidebarPreferences(previous.userPreferences, key),
          target,
          pinned
        );
        queryClient.setQueryData<UserMe>(userKeys.me, {
          ...previous,
          userPreferences: withSidebarPreferences(previous.userPreferences, key, next),
        });
      }
      return { previous };
    },
    onError: (error: Error, _variables: PinVariables, context: PinContext | undefined) => {
      console.warn("[boards] saving a board pin failed", error.message);
      if (context?.previous) queryClient.setQueryData(userKeys.me, context.previous);
      toast.error(translate("boardsPinSaveError"));
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: userKeys.me }),
  });
  const { mutate } = save;

  const isPinned = useCallback(
    (target: PinTarget): boolean => isBoardPinned(sidebar, target),
    [sidebar]
  );

  /**
   * Pins an unpinned board, unpins a pinned one. Does nothing until the user
   * and the active organization are loaded.
   */
  const togglePin = useCallback(
    (target: Pick<BoardRow, "id" | "parentId">) => {
      const current: UserMe | undefined = queryClient.getQueryData<UserMe>(userKeys.me);
      if (!current || !organizationKey) return;
      const pinned: boolean = isBoardPinned(
        readSidebarPreferences(current.userPreferences, organizationKey),
        target
      );
      mutate({ organizationKey, target, pinned: !pinned });
    },
    [queryClient, mutate, organizationKey]
  );

  return { sidebar, ready: me.isSuccess && organizationKey !== null, isPinned, togglePin };
}
