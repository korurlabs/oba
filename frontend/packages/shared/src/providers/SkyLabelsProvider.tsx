"use client";

import { SkyLabelsProvider as SkyLabelsContextProvider } from "@oba/ui/sky/labels";
import { useTranslations } from "next-intl";
import { useMemo } from "react";

/**
 * Gives sky's own screen-reader texts, such as the name of a dialog's close
 * button or the menu toggle, in the user's language, read once from the shared `common` messages.
 */
export function SkyLabelsProvider({ children }: { children: React.ReactNode }) {
  const t = useTranslations("common");
  // One labels object per language, so the sky parts that read it do not
  // re-render on every render of the app around them.
  const labels = useMemo(
    () => ({
      close: t("close"),
      toggleMenu: t("toggleMenu"),
      menu: t("menu"),
      menuDescription: t("menuDescription"),
      resizeMenu: t("resizeMenu"),
    }),
    [t]
  );
  return <SkyLabelsContextProvider labels={labels}>{children}</SkyLabelsContextProvider>;
}
