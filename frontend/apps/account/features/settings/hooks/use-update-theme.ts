"use client";

import { useMutation } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { useUpdateUserPreferences } from "@oba/shared/features/users/hooks/use-update-user-preferences";

/**
 * Saves the theme in the signed-in user's preferences (`PUT /users/me`),
 * merged over the preferences the server holds so the others are kept.
 *
 * The save rejects when the server refuses it, so that `onError` runs and the
 * failure is shown.
 *
 * There is no success toast: the caller applies the theme in its own
 * `onSuccess`, and the changed theme is the confirmation. Cache invalidation
 * of `USERS_KEYS.me` is done by `useUpdateUserPreferences`.
 */
export function useUpdateTheme() {
  const t = useTranslations("settings");
  const { mutateAsync: updatePreferences } = useUpdateUserPreferences();

  return useMutation({
    mutationFn: (theme: string) => updatePreferences((current) => ({ ...current, theme })),
    onError: (error: Error) => {
      console.error("[use-update-theme] theme save failed:", error);
      toast.error(t("themeUpdateError"));
    },
  });
}
