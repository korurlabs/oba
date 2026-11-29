"use client";

import { useCallback } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { useTheme } from "next-themes";
import { toast } from "sonner";
import { USERS_KEYS } from "@oba/shared/features/users/hooks/use-get-me";
import { useUpdateMe } from "@oba/shared/features/users/hooks/use-update-me";
import type { UserMe } from "@oba/shared/features/users/schema";
import type { ApiResponse } from "@oba/shared/schema";

/** The state of the account menu's Dark mode switch, as `ProfileDropdown` takes it. */
export interface DarkMode {
  isDark: boolean;
  /** Settles once the theme is saved and applied, or the failure is shown. */
  onChange: (isDark: boolean) => Promise<void>;
}

/**
 * The account menu's Dark mode switch. The theme is the Oba-wide `theme`
 * preference of the signed-in user, so a change follows the user to every
 * Oba app and device. It is saved first (`PUT /users/me`, merged over the
 * cached preferences so the others are kept) and applied once the save went
 * through, as the account app's theme setting does; a failed save keeps the
 * current theme and says so. A choice made while one is saving is ignored.
 */
export function useDarkMode(): DarkMode {
  const t = useTranslations("common");
  const { resolvedTheme, setTheme } = useTheme();
  const queryClient = useQueryClient();
  const { mutateAsync: updateMe, isPending } = useUpdateMe();

  const onChange = useCallback(
    async (isDark: boolean) => {
      if (isPending) return;
      const theme = isDark ? "dark" : "light";
      const me = queryClient.getQueryData<ApiResponse<UserMe>>(USERS_KEYS.me);
      try {
        await updateMe({ userPreferences: { ...(me?.data?.userPreferences ?? {}), theme } });
        setTheme(theme);
      } catch (error) {
        console.error("[use-dark-mode] theme save failed:", error);
        toast.error(t("themeSaveError"));
      }
    },
    [isPending, queryClient, updateMe, setTheme, t]
  );

  return { isDark: resolvedTheme === "dark", onChange };
}
