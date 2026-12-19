"use client";

import { useTheme } from "next-themes";
import { useEffect } from "react";

import { USER_THEME_VALUES, type UserThemePreferenceValue } from "@oba/shared/features/users";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";

/** The stored `theme` preference when it is one the theme provider knows, otherwise null. */
export function storedTheme(value: unknown): UserThemePreferenceValue | null {
  if (typeof value !== "string") return null;
  const theme = value.trim();
  return USER_THEME_VALUES.find((known) => known === theme) ?? null;
}

/**
 * Applies the theme stored in the signed-in user's preferences, so a theme
 * chosen in another Oba app, or on another device, holds in Kaya from its
 * first load. The user comes from the shared `GET /users/me`, which the
 * organization selector and the account menu read too.
 *
 * The other apps get this from the shared account session sync, which also
 * keeps the session's pending invitations in step. Kaya's own sign-in keeps no
 * pending invitations in its session, so that half would refresh the session
 * on every load for a user with an invitation and gain nothing; Kaya applies
 * the theme alone.
 *
 * Call it once per page, inside the session, query-client and theme providers.
 */
export function useStoredTheme(): void {
  const { data: user } = useGetMe();
  const theme = storedTheme(user?.data?.userPreferences?.theme);
  const { setTheme } = useTheme();

  useEffect(() => {
    if (theme === null) return;
    setTheme(theme);
    // eslint-disable-next-line react-hooks/exhaustive-deps -- next-themes gives setTheme a new identity on every theme change; depending on it would apply the stored theme again after each change.
  }, [theme]);
}
