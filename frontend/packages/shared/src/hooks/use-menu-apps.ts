"use client";

import { menuApps, type MenuApp, type ObaAppId } from "../constants/apps";
import { canOpenApp } from "../features/organizations/lib/app-access";
import { useGetMe } from "../features/users/hooks/use-get-me";
import { useRuntimeConfig } from "../providers/RuntimeConfigProvider";

/**
 * The apps to offer the user inside the app `currentAppId`, in menu order and
 * with their addresses in this deployment.
 *
 * An app is listed only when it has something to show the user (see
 * `canOpenApp`); the current app is always listed.
 *
 * While the user is unknown (loading, or the load failed) Ulak stays hidden,
 * so that a member never sees a link that leads nowhere. The other apps stay
 * listed in that state, because most users can open them and the API refuses
 * them anyway when no grant exists; hiding them would make them flicker.
 */
export function useMenuApps(currentAppId: ObaAppId): MenuApp[] {
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const config = useRuntimeConfig();

  return menuApps(config).filter((app) => {
    if (app.id === currentAppId) return true;
    if (!me && app.id !== "ulak") return true;
    return canOpenApp(me, app.id);
  });
}
