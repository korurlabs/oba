import { GrantedApp, type UserMe } from "@oba/shared/features/users/schema";

import { API_ROUTES, type ChatSurfaceRoutes } from "@/lib/apiRoutes";

/*
 * Which chat surface the Chat tab reads, per organization, from the grants `GET /users/me` last
 * reported: a member who holds Chat reads every channel on `/chat`, a Kazan-only member reads
 * Updates and Pull Requests on `/kazan/chat`. No native import, so `bun test` covers it.
 */

let organizationsWithChat: ReadonlySet<string> = new Set<string>();

/** Ids of the user's ACTIVE organizations whose grants include Chat. */
export function chatOrganizationIds(me: UserMe | undefined): string[] {
  return (me?.organizations ?? [])
    .filter(
      (organization) =>
        organization.organizationStatus === "ACTIVE" &&
        (organization.apps?.includes(GrantedApp.CHAT) ?? false)
    )
    .map((organization) => organization.id);
}

/** Keeps the organizations whose grants include Chat; called with every fresh `GET /users/me`. */
export function rememberChatOrganizations(me: UserMe): void {
  organizationsWithChat = new Set(chatOrganizationIds(me));
}

/** True when the last `GET /users/me` reported Chat in this organization. */
export function grantsChat(organizationId: string | null): boolean {
  return organizationId !== null && organizationsWithChat.has(organizationId);
}

/**
 * The surface for this organization. Before the profile is read `/kazan/chat` is the safe choice:
 * every user of this app holds Kazan.
 */
export function chatRoutesFor(organizationId: string | null): ChatSurfaceRoutes {
  return grantsChat(organizationId) ? API_ROUTES.chat : API_ROUTES.kazanChat;
}
