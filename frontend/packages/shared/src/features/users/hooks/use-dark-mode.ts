"use client";

import { useCallback } from "react";
import { useTranslations } from "next-intl";
import { useTheme } from "next-themes";
import { toast } from "sonner";
import { useUpdateUserPreferences } from "./use-update-user-preferences";

/** The state of the account menu's Dark mode switch, as `ProfileDropdown` takes it in every app. */
export interface DarkMode {
  isDark: boolean;
  /** Settles once the theme is saved and applied, or the failure is shown. */
  onChange: (isDark: boolean) => Promise<void>;
}

/**
 * The account menu's Dark mode switch. The theme is the Oba-wide `theme`
 * preference of the signed-in user, so a change follows the user to every
 * Oba app and device. It is saved first (`PUT /users/me`, merged over the
 * preferences the server holds so the others are kept) and applied once the save went
 * through, as the account app's theme setting does; a failed save keeps the
 * current theme and says so. A choice made while one is saving is ignored.
 * The error text is `common.themeSaveError`: the shared messages carry it, and
 * an app whose own `common` replaces the shared one (Kazan) repeats it.
 */
export function useDarkMode(): DarkMode {
  const t = useTranslations("common");
  const { resolvedTheme, setTheme } = useTheme();
  const { mutateAsync: updatePreferences, isPending } = useUpdateUserPreferences();

  const onChange = useCallback(
    async (isDark: boolean) => {
      if (isPending) return;
      const theme = isDark ? "dark" : "light";
      try {
        await updatePreferences((current) => ({ ...current, theme }));
        setTheme(theme);
      } catch (error) {
        console.error("[use-dark-mode] theme save failed:", error);
        toast.error(t("themeSaveError"));
      }
    },
    [isPending, updatePreferences, setTheme, t]
  );

  return { isDark: resolvedTheme === "dark", onChange };
}
