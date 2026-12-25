"use client";

import { createContext, useContext } from "react";
import { useSession } from "next-auth/react";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import {
  chatAccessOf,
  NO_ORGANIZATION_CHAT_ACCESS,
  OPEN_CHAT_ACCESS,
  PENDING_CHAT_ACCESS,
  type ChatAccess,
} from "./chat-access";

export { isChatShut, type ChatAccess } from "./chat-access";

/** The answer the dashboard layout computed on the server for this page load. */
const ServerChatAccessContext = createContext<ChatAccess>(PENDING_CHAT_ACCESS);

interface ChatAccessProviderProps {
  /** `getServerChatAccess()` of the request that rendered the layout. */
  serverAccess: ChatAccess;
  children: React.ReactNode;
}

/**
 * Hands the server's answer to `useChatAccess`. The session is not part of
 * the server HTML, so `useSession` is loading on the first render; the
 * server's answer covers that moment. Without it, every Chat query would
 * wait for the session request, and the panel would not be in the HTML.
 */
export function ChatAccessProvider({ serverAccess, children }: ChatAccessProviderProps) {
  return <ServerChatAccessContext value={serverAccess}>{children}</ServerChatAccessContext>;
}

/**
 * The one answer to "is Chat open in the selected organization", read by
 * the access gate and by every Chat query that runs on all dashboard pages.
 * The API refuses each Chat call without an organization and in an
 * organization that does not grant the app, so those queries wait for `open`
 * instead of collecting refusals behind the gate.
 *
 * The selected organization is the session default, the one the API client
 * sends as `X-Organization-ID`. Without one the answer is `noOrganization`
 * (no organization chosen). Chat is open when the API is left to decide:
 * the user could not be loaded, the session has no token to load it with, or
 * the selected organization is not among the user's memberships (a stale
 * default). The
 * last good user is kept through a failed refetch, so a failed refetch does
 * not open or close Chat.
 *
 * While the session loads, the answer is the one the dashboard layout
 * computed on the server (`ChatAccessProvider`). The layout also hydrates
 * the user, so once the session is there the answer is known at once.
 */
export function useChatAccess(): ChatAccess {
  const serverAccess = useContext(ServerChatAccessContext);
  const { data: session, status: sessionStatus } = useSession();
  const { data: meResponse, isError: meFailed } = useGetMe();

  if (!session) return sessionStatus === "loading" ? serverAccess : OPEN_CHAT_ACCESS;

  const selectedOrganizationId = session.user?.defaultOrganizationId;
  if (!selectedOrganizationId) return NO_ORGANIZATION_CHAT_ACCESS;

  const me = meResponse?.data;
  if (!me) return meFailed || !session.accessToken ? OPEN_CHAT_ACCESS : PENDING_CHAT_ACCESS;

  return chatAccessOf(selectedOrganizationId, me);
}

/** True when Chat calls may go out: the `enabled` guard of every query that runs on all dashboard pages. */
export function useChatOpen(): boolean {
  return useChatAccess().status === "open";
}
