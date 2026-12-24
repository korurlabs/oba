"use client";

import { useEffect, useRef } from "react";
import { useSession } from "next-auth/react";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";

/**
 * Lets Mail follow an organization switch made in another Oba app.
 *
 * The other apps read the switch from the session they share. Mail has a
 * session of its own, so it asks the API for the user's default organization
 * whenever its window gets the focus, and refreshes its session when that
 * names another organization. `OrganizationSyncProvider` then loads the
 * page's data for it.
 */
export function useAccountOrganizationSync() {
  const { data: session, update } = useSession();
  const { data: me, refetch } = useGetMe();
  const isUpdatingRef = useRef(false);

  const hasBoth = Boolean(me?.data && session?.user);
  const accountOrganizationId = me?.data?.defaultOrganizationId ?? null;
  const sessionOrganizationId = session?.user?.defaultOrganizationId ?? null;

  useEffect(() => {
    // A failed read is logged by useGetMe and leaves the last known user in place.
    const onFocus = () => void refetch();
    window.addEventListener("focus", onFocus);
    return () => window.removeEventListener("focus", onFocus);
  }, [refetch]);

  useEffect(() => {
    if (!hasBoth || accountOrganizationId === sessionOrganizationId || isUpdatingRef.current)
      return;

    isUpdatingRef.current = true;
    // The empty object makes next-auth send the POST that reads the user from
    // the API again; a bare update() returns the session unchanged.
    update({})
      .catch((error: unknown) => {
        // Not shown to the user: nothing they did failed, Mail stays in the
        // organization it names in the top bar.
        console.error("[mail] organization sync failed:", error);
      })
      .finally(() => {
        isUpdatingRef.current = false;
      });
    // eslint-disable-next-line react-hooks/exhaustive-deps -- next-auth makes a new update() on every session change; only a changed organization may start a refresh.
  }, [hasBoth, accountOrganizationId, sessionOrganizationId]);
}
