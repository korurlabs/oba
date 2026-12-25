/**
 * Chat access on the Next server, for the dashboard layout and for every
 * page that calls the Chat API while it renders. Imported by server
 * components only.
 *
 * The API refuses every Chat call without a selected organization and in an
 * organization that does not grant the app. The browser then shows the
 * choose-an-organization screen or the no-access panel, so a server page that
 * still calls the API there only fills the server log with refusals, or fails
 * its render. Each such page asks `isChatClosedOnServer` first.
 */

import { cache } from "react";
import { auth } from "@oba/shared/libs/auth";
import { usersApi } from "@oba/shared/features/users/hooks/use-get-me";
import {
  isChatShut,
  chatAccessOf,
  NO_ORGANIZATION_CHAT_ACCESS,
  PENDING_CHAT_ACCESS,
  type ChatAccess,
} from "./chat-access";

/** The value `useGetMe` caches; the users api module has no package export of its own. */
type UserMeResponse = Awaited<ReturnType<typeof usersApi.getMe>>;

/**
 * The current user ("me") as `useGetMe` caches it, or null when it could not
 * be loaded. Once per request: the layout and the page of one request share
 * the call, and it reads the session itself, so every caller gets the same
 * answer. Only a successful response is returned, so a caller never seeds a
 * failure into the cache (see `prefetchMe`).
 */
export const loadServerMe = cache(async (): Promise<UserMeResponse | null> => {
  const accessToken = (await auth())?.accessToken;
  // Without a token the dashboard layout sends the user to sign in.
  if (!accessToken) return null;

  // `usersApi.getMe` never rejects: a failure resolves with `success: false`.
  const response = await usersApi.getMe(accessToken);
  if (response.success && response.data) return response;

  console.error(
    "[chat-access] me load failed, Chat access is decided on the client:",
    response.error ?? response.message
  );
  return null;
});

/**
 * The server's answer to "is Chat open in the selected organization", with
 * the same rules as `useChatAccess`. `pending` means the server could not
 * load the user; the browser then decides once it has loaded the user itself.
 * The user is loaded only when an organization is selected: without one the
 * answer is `noOrganization`.
 */
export const getServerChatAccess = cache(async (): Promise<ChatAccess> => {
  const session = await auth();
  const selectedOrganizationId = session?.user?.defaultOrganizationId;
  if (!selectedOrganizationId) return NO_ORGANIZATION_CHAT_ACCESS;

  const me = await loadServerMe();
  return me?.data ? chatAccessOf(selectedOrganizationId, me.data) : PENDING_CHAT_ACCESS;
});

/**
 * True when a server component must not call the Chat API: no organization
 * is selected, or the selected one does not grant Chat to the user. False
 * when the answer is not known: the call then goes out, and the API decides,
 * as before.
 */
export async function isChatClosedOnServer(): Promise<boolean> {
  return isChatShut(await getServerChatAccess());
}
