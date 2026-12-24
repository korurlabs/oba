"use client";

import { useTranslations } from "next-intl";
import { APP_MARKS, type ObaAppId } from "../../constants/apps";

/**
 * The logo at the start of an app's top bar: the app's mark beside its name,
 * the same pair the app menu shows. The name is text, so it takes the app's
 * font and theme. The header links it to the app's start page.
 */
export function AppLogo({ appId }: { appId: ObaAppId }) {
  const t = useTranslations("apps");
  const Mark = APP_MARKS[appId];

  return (
    <span className="text-foreground flex items-center gap-2 text-base leading-none font-semibold min-[480px]:gap-2.5 min-[480px]:text-lg">
      <Mark className="size-6 shrink-0 min-[480px]:size-[26px]" />
      {t(`${appId}.name`)}
    </span>
  );
}
