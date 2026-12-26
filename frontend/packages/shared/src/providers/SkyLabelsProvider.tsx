"use client";

import { SkyLabelsProvider as SkyLabelsContextProvider } from "@oba/ui/sky/labels";
import { useTranslations } from "next-intl";
import { useMemo } from "react";

/**
 * Gives sky's own screen-reader texts, such as the name of a dialog's close
 * button or the menu toggle, in the user's language, read once from the shared
 * `common` and `appMenu` messages. An app's own `common` replaces the shared
 * one as a whole, so the texts of the menu's foot have a namespace of their own.
 */
export function SkyLabelsProvider({ children }: { children: React.ReactNode }) {
  const t = useTranslations("common");
  const tMenu = useTranslations("appMenu");
  // One labels object per language, so the sky parts that read it do not
  // re-render on every render of the app around them.
  const labels = useMemo(
    () => ({
      close: t("close"),
      toggleMenu: t("toggleMenu"),
      menu: t("menu"),
      menuDescription: t("menuDescription"),
      resizeMenu: t("resizeMenu"),
      collapse: tMenu("collapse"),
      collapseMenu: tMenu("collapseMenu"),
      expandMenu: tMenu("expandMenu"),
    }),
    [t, tMenu]
  );
  return <SkyLabelsContextProvider labels={labels}>{children}</SkyLabelsContextProvider>;
}
