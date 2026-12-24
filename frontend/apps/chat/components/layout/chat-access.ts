/**
 * The decision "is Chat open in the selected organization", shared by the
 * client hook `useChatAccess` and the server loader in
 * `chat-access-server.ts`, so the server and the browser answer alike.
 *
 * Not marked "use client": a server component calls `chatAccessOf`, and in a
 * "use client" module it would be a client reference that cannot be called.
 */

import { hasApp } from "@oba/shared/features/organizations/lib/app-access";
import { GrantedApp, type UserMe, type UserOrganization } from "@oba/shared/features/users/schema";

/**
 * Whether Chat is open in the selected organization.
 *
 * - `pending`: the session or the user is still loading, so it is not known yet.
 * - `open`: Chat calls may go out.
 * - `noOrganization`: no organization is chosen, as for a new user or one
 *   whose default organization is gone.
 *   Every Chat space, channel and message belongs to an organization, and the
 *   API refuses those calls without one.
 * - `closed`: the selected organization does not grant Chat to the user;
 *   `organization` is that organization.
 */
export type ChatAccess =
  | { status: "pending" }
  | { status: "open" }
  | { status: "noOrganization" }
  | { status: "closed"; organization: UserOrganization };

export const PENDING_CHAT_ACCESS: ChatAccess = { status: "pending" };
export const OPEN_CHAT_ACCESS: ChatAccess = { status: "open" };
export const NO_ORGANIZATION_CHAT_ACCESS: ChatAccess = { status: "noOrganization" };

/**
 * True when it is known that no Chat call may go out: no organization is
 * selected, or the selected one does not grant Chat. False while pending,
 * because the answer may still be `open`.
 */
export function isChatShut(access: ChatAccess): boolean {
  return access.status === "noOrganization" || access.status === "closed";
}

/**
 * The answer for a loaded user. Chat needs a selected organization. It is
 * open when the selected organization is not among the user's memberships (a
 * stale default; the API decides), and closed only in a membership that does
 * not grant Chat.
 */
export function chatAccessOf(
  selectedOrganizationId: string | null | undefined,
  me: UserMe
): ChatAccess {
  if (!selectedOrganizationId) return NO_ORGANIZATION_CHAT_ACCESS;
  const organization = me.organizations?.find((org) => org.id === selectedOrganizationId);
  if (!organization || hasApp(organization, GrantedApp.CHAT)) return OPEN_CHAT_ACCESS;
  return { status: "closed", organization };
}
