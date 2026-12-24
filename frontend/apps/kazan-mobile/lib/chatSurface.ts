import { GrantedApp, type UserMe } from "@oba/shared/features/users/schema";

import { API_ROUTES, type ChatSurfaceRoutes } from "@/lib/apiRoutes";

/*
 * Which chat surface the Chat tab reads. Every user of this app holds Kazan;
 * a member who also holds Chat reads every channel on `/chat`, a Kazan-only
 * member reads the Updates and Pull Requests channels on `/kazan/chat`,
 * where Kazan keeps them. Both surfaces serve the same reads, so the tab
 * picks one per organization from the grants `GET /users/me` last reported.
 * No native or React import, so `bun test` covers it.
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
 * The surface for this organization: `/chat` when it grants Chat, else
 * `/kazan/chat`. Before the profile is read the Kazan surface is the safe
 * choice, because every user of this app holds Kazan and it serves every
 * channel the reader may read.
 */
export function chatRoutesFor(organizationId: string | null): ChatSurfaceRoutes {
  return grantsChat(organizationId) ? API_ROUTES.chat : API_ROUTES.kazanChat;
}
