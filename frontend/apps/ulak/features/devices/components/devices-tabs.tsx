"use client";

import { useTranslations } from "next-intl";
import { usePathname, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Tabs, TabsList, TabsTrigger } from "@oba/ui/sky/tabs";

/** The pages of Devices, in tab order. */
export const DEVICES_TABS = [
  { id: "devices", href: "/devices" },
  { id: "policy", href: "/devices/policy" },
] as const;

/**
 * The tab row of Devices: the managed Macs and the baseline they must meet.
 * Each tab is a page, so the row marks the page in view and switching a tab
 * opens the other page.
 */
export function DevicesTabs() {
  const t = useTranslations("devices.tabs");
  const router = useRouter();
  const pathname = usePathname();
  const current = DEVICES_TABS.find((tab) => tab.href === pathname)?.href;

  return (
    <Tabs
      value={current}
      onValueChange={(href) => {
        if (href !== current) router.push(href);
      }}
    >
      <TabsList aria-label={t("label")}>
        {DEVICES_TABS.map((tab) => (
          <TabsTrigger key={tab.id} value={tab.href}>
            {t(tab.id)}
          </TabsTrigger>
        ))}
      </TabsList>
    </Tabs>
  );
}
