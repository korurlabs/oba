"use client";

import { useTranslations } from "next-intl";
import { usePathname, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Tabs, TabsList, TabsTrigger } from "@oba/ui/sky/tabs";

/** The pages of Organization settings, in tab order. */
export const SETTINGS_TABS = [
  { id: "organization", href: "/settings" },
  { id: "apps", href: "/settings/apps" },
] as const;

/**
 * The tab row of Organization settings: the organization's own details and
 * its apps' settings. Each tab is a page, so the row marks the page in view
 * and switching a tab opens the other page, as the sky tabs switch views.
 */
export function SettingsTabs() {
  const t = useTranslations("settingsTabs");
  const router = useRouter();
  const pathname = usePathname();
  const current = SETTINGS_TABS.find((tab) => tab.href === pathname)?.href;

  return (
    <Tabs
      value={current}
      onValueChange={(href) => {
        if (href !== current) router.push(href);
      }}
    >
      <TabsList aria-label={t("label")}>
        {SETTINGS_TABS.map((tab) => (
          <TabsTrigger key={tab.id} value={tab.href}>
            {t(tab.id)}
          </TabsTrigger>
        ))}
      </TabsList>
    </Tabs>
  );
}
