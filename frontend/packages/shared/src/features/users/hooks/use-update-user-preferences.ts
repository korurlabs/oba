import { useMutation, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { useSession } from "next-auth/react";
import { usersApi, type UserMeResponse } from "../api";
import { getUserUpdateHeaders } from "../api/update-headers";
import type { UserPreferences } from "../schema";
import { USERS_KEYS } from "./use-get-me";
import { getClientSession } from "../../../libs/auth/client-session";

/**
 * Builds the preferences to save from the ones the server holds now. It gets
 * its own copy of the map, and returns the whole map: `PUT /users/me` replaces
 * every preference, so a key it leaves out is deleted.
 */
export type UserPreferencesUpdate = (current: UserPreferences) => UserPreferences;

/** The two calls a preferences write makes; `usersApi` outside of tests. */
type UsersApi = Pick<typeof usersApi, "getMe" | "updateMe">;

let pendingWrites: Promise<unknown> = Promise.resolve();

/** Runs the writes of this tab one after another, each after the last one ended. */
function queueWrite<T>(write: () => Promise<T>): Promise<T> {
  const run = pendingWrites.then(write, write);
  pendingWrites = run.catch(() => undefined);
  return run;
}

/**
 * Reads the user from the server, applies `update` to the preferences it
 * holds and saves the result, after every earlier write of this tab ended.
 * Rejects when the server refuses the read or the write; nothing is written
 * when the read fails. On success the cached user holds the saved
 * preferences.
 */
export function writeUserPreferences(
  queryClient: QueryClient,
  token: string | undefined,
  update: UserPreferencesUpdate,
  api: UsersApi = usersApi,
  headers?: Readonly<Record<string, string>>,
): Promise<UserMeResponse> {
  return queueWrite(async () => {
    const fresh = await api.getMe(token);
    if (fresh.success !== true || !fresh.data) {
      throw new Error(fresh.error?.message || fresh.message || "GET /users/me was rejected", {
        cause: fresh.error,
      });
    }

    const userPreferences = update({ ...(fresh.data.userPreferences ?? {}) });
    const saved = await api.updateMe(token, { userPreferences }, headers);
    if (saved.success !== true) {
      throw new Error(saved.error?.message || saved.message || "PUT /users/me was rejected", {
        cause: saved.error,
      });
    }

    queryClient.setQueryData<UserMeResponse>(USERS_KEYS.me, {
      ...fresh,
      data: { ...fresh.data, userPreferences },
    });
    return saved;
  });
}

/**
 * Changes some of the signed-in user's preferences and keeps the others.
 *
 * `PUT /users/me` replaces the whole preferences map, so a save built from the
 * cached user puts back every key that changed since that copy was read: a tab
 * left open in the background, or a save started while another one was in
 * flight, used to undo pinned boards, saved filters and column layouts made
 * elsewhere. Here each save reads the user from the server right before it
 * writes and builds on that copy, and the saves of one tab wait for each
 * other, so a save changes only the keys its update changes.
 *
 * Two tabs that save within the same round trip can still overwrite each
 * other; closing that window needs a merge on the server.
 *
 * After the save the cached user holds the saved preferences, so the next
 * reader in this tab sees them before the refetch ends. Like `useUpdateMe`,
 * the mutation rejects when the server refuses the read or the write, and each
 * caller shows its own message.
 */
export function useUpdateUserPreferences() {
  const { data: session } = useSession();
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async (update: UserPreferencesUpdate): Promise<UserMeResponse> => {
      const headers = getUserUpdateHeaders();
      // Read at request time, as `useUpdateMe` does: the `useSession` state
      // can hold an expired token.
      const current = await getClientSession();
      return writeUserPreferences(
        queryClient,
        current?.accessToken ?? session?.accessToken,
        update,
        usersApi,
        headers,
      );
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: USERS_KEYS.me });
    },
  });
}
