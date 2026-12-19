"use client";

import { SkyLabelsProvider as SkyLabelsContextProvider } from "@oba/ui/sky/labels";
import { useTranslations } from "next-intl";

/**
 * Gives sky's own screen-reader texts, such as the name of a dialog's close
 * button, in the user's language, read once from the shared `common` messages.
 */
export function SkyLabelsProvider({ children }: { children: React.ReactNode }) {
  const t = useTranslations("common");
  return (
    <SkyLabelsContextProvider labels={{ close: t("close") }}>{children}</SkyLabelsContextProvider>
  );
}
