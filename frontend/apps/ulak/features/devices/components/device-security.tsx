"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Badge } from "@oba/ui/sky/badge";
import type { DeviceSecurity as DeviceSecurityState } from "../schemas";

/**
 * A protection that is on reads green and one that is off amber, because the
 * Mac is exposed; one the Mac did not report reads grey, never as off.
 */
function protectionBadge(enabled: boolean | null) {
  if (enabled === null) return { variant: "muted", key: "unknown" } as const;
  return enabled
    ? ({ variant: "success", key: "on" } as const)
    : ({ variant: "warning", key: "off" } as const);
}

/**
 * The security state the Mac last reported: FileVault, the application
 * firewall and System Integrity Protection, with the time Ulak read them in
 * the viewer's zone. Before the Mac's first security answer the section says
 * so instead of showing three unknown values.
 */
export function DeviceSecurity({ security }: { security: DeviceSecurityState | null }) {
  const t = useTranslations("devices.security");
  const { formatDateTime } = useDateFormat();
  const rows = security
    ? ([
        ["fileVault", security.fileVaultEnabled],
        ["firewall", security.firewallEnabled],
        ["systemIntegrityProtection", security.systemIntegrityProtectionEnabled],
      ] as const)
    : [];

  return (
    <section className="flex flex-col gap-3" aria-labelledby="device-security-title">
      <h2 id="device-security-title" className="text-base font-medium">
        {t("title")}
      </h2>
      {security ? (
        <dl className="grid grid-cols-[max-content_1fr] gap-x-4 gap-y-2 text-sm">
          {rows.map(([item, enabled]) => {
            const badge = protectionBadge(enabled);
            return (
              <div key={item} className="contents">
                <dt className="text-muted-foreground">{t(`items.${item}`)}</dt>
                <dd>
                  <Badge variant={badge.variant}>{t(`states.${badge.key}`)}</Badge>
                </dd>
              </div>
            );
          })}
          <dt className="text-muted-foreground">{t("collectedAt")}</dt>
          <dd>{formatDateTime(security.collectedAt)}</dd>
        </dl>
      ) : (
        <p className="text-muted-foreground text-sm">{t("notReported")}</p>
      )}
    </section>
  );
}
