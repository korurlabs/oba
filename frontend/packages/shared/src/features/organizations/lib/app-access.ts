import { GRANTED_APP_OF, type MenuAppId, type ObaAppId } from "../../../constants/apps";
import type { GrantedApp, UserMe, UserOrganization } from "../../users/schema";
import { canManageOrganizations } from "./managed-organizations";

/**
 * True when the user can open `app` in this organization. A membership without
 * an `apps` list comes from an API that does not report app access, and counts
 * as no access: the API is the enforcement, so a client never shows more than
 * the API confirmed.
 */
export function hasApp(organization: UserOrganization, app: GrantedApp): boolean {
  return organization.apps?.includes(app) ?? false;
}

/**
 * The ACTIVE organizations where the user can open `app`. The API refuses every
 * call in a disabled organization, so a disabled one never counts. `/users/me`
 * lists only the user's active memberships.
 */
export function organizationsWithApp(
  me: UserMe | null | undefined,
  app: GrantedApp
): UserOrganization[] {
  return (me?.organizations ?? []).filter(
    (organization) => organization.organizationStatus === "ACTIVE" && hasApp(organization, app)
  );
}

/**
 * True when the app has something to show the user. False while the user is
 * unknown (not loaded, or the load failed), except for the apps open to every
 * user; a caller that must not hide an app in that state checks for a loaded
 * user first.
 *
 * - Account and Vault are open to every user; Vault keeps its own access rules.
 * - Ulak needs an organization the user manages.
 * - Mail needs an ACTIVE organization; it has no grant of its own.
 * - Chat is a page of Kazan, so it needs an ACTIVE organization that grants
 *   both: without Kazan the page is closed, and without Chat the API lists
 *   none of its channels.
 * - Every other app needs an ACTIVE organization that grants it.
 */
export function canOpenApp(me: UserMe | null | undefined, appId: ObaAppId | MenuAppId): boolean {
  switch (appId) {
    case "account":
    case "vault":
      return true;
    case "ulak":
      return canManageOrganizations(me);
    case "mail":
      return (me?.organizations ?? []).some(
        (organization) => organization.organizationStatus === "ACTIVE"
      );
    case "chat":
      return organizationsWithApp(me, "KAZAN").some((organization) => hasApp(organization, "CHAT"));
    default: {
      const app = GRANTED_APP_OF[appId];
      return app !== undefined && organizationsWithApp(me, app).length > 0;
    }
  }
}
