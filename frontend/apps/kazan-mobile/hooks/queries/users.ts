import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  userMeSchema,
  type UserMe,
  type UserProfileUpdate,
} from "@oba/shared/features/users/schema";

import { api, readData } from "@/lib/api";
import { API_ROUTES } from "@/lib/apiRoutes";
import { rememberChatOrganizations } from "@/lib/chatSurface";
import { toProfileUpdate, type ProfileFormValues } from "@/lib/schemas/users";

/** Query keys of the signed-in user. Not organization-scoped: the profile spans every organization. */
export const userKeys = {
  all: ["users"] as const,
  me: ["users", "me"] as const,
};

/** `GET /users/me`: the profile with `defaultOrganizationId`, `organizations` and `pendingInvitations`. */
export async function fetchMe(): Promise<UserMe> {
  const response = await api.get(API_ROUTES.users.me);
  const me: UserMe = readData(userMeSchema, response.data);
  rememberChatOrganizations(me);
  return me;
}

/** The signed-in user. `enabled` is false while no session exists. */
export function useMe(enabled: boolean) {
  return useQuery({ queryKey: userKeys.me, queryFn: fetchMe, enabled });
}

/**
 * `PUT /users/me` with only the preferences. The backend replaces every
 * preference with the ones sent, so the caller sends the whole record with
 * its own key changed. Silent: each caller (the chat channel order, pinned
 * boards) toasts its own failure, naming what was not saved.
 */
export async function saveUserPreferences(
  userPreferences: Record<string, unknown>
): Promise<UserMe> {
  const response = await api.put(
    API_ROUTES.users.me,
    { userPreferences },
    {
      _silentErrors: true,
    }
  );
  return readData(userMeSchema, response.data);
}

let pendingPreferenceWrites: Promise<unknown> = Promise.resolve();

/**
 * Changes some preferences and keeps the others: reads the user from the
 * server, applies `update` to the preferences it holds and saves the result.
 *
 * `PUT /users/me` replaces every preference, so a save built from the cached
 * user put back every key changed since that copy was read, on the web or on
 * this phone by a save still in flight. Building on a fresh read, with the
 * writes of this app one after another, changes only the keys `update`
 * changes. Rejects, without writing, when the read fails.
 */
export function updateUserPreferences(
  update: (current: Record<string, unknown>) => Record<string, unknown>
): Promise<UserMe> {
  const write = async (): Promise<UserMe> => {
    const fresh: UserMe = await fetchMe();
    return saveUserPreferences(update({ ...(fresh.userPreferences ?? {}) }));
  };
  const run: Promise<UserMe> = pendingPreferenceWrites.then(write, write);
  pendingPreferenceWrites = run.catch(() => undefined);
  return run;
}

/**
 * `PUT /users/me` with the first and last name.
 *
 * The backend rebuilds the whole embedded profile from the request, so a
 * field missing from it would come back null. The form values are merged over
 * the loaded profile, which keeps the phone number, position, preferred
 * language and gender as they are.
 *
 * The PUT answers with `pendingInvitations: null` whatever invitations are
 * pending, so writing the answer into the cache would hide them; the profile
 * is read again instead. `onSuccess` returns that refetch, so the save stays pending until the
 * screen shows the saved names.
 *
 * A failure rejects: the app-wide toast reports a failed write, and the
 * screen shows a validation error under its field.
 */
export function useUpdateProfile() {
  const queryClient = useQueryClient();
  return useMutation<void, Error, ProfileFormValues>({
    mutationFn: async (values: ProfileFormValues) => {
      const me: UserMe | undefined = queryClient.getQueryData<UserMe>(userKeys.me);
      if (!me) {
        // Without the current profile the merge would null the other fields.
        throw new Error("The current user is not loaded; the profile was not saved");
      }
      const profile: UserProfileUpdate = toProfileUpdate(me.profile, values);
      await api.put(API_ROUTES.users.me, { profile });
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: userKeys.me }),
    onError: (error: Error) => {
      console.warn("[account] saving the profile failed", error.message);
    },
  });
}

/**
 * `DELETE /users/me`: disables the account in every Korur app. The request
 * is sent with `_silentErrors`, because the caller explains the refusal
 * itself (the sole owner of an organization cannot leave it ownerless) and a
 * second, generic toast would contradict it. Signing out afterwards is the
 * caller's step, so it can tell the user which of the two failed.
 */
export function useDeleteAccount() {
  return useMutation<void, Error, void>({
    mutationFn: async () => {
      await api.delete(API_ROUTES.users.me, { _silentErrors: true });
    },
    onError: (error: Error) => {
      console.warn("[account] deleting the account failed", error.message);
    },
  });
}
