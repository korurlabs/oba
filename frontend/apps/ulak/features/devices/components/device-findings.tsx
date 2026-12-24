"use client";

import { useTranslations } from "next-intl";
import { ExternalLink } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useRuntimeConfig } from "@oba/shared/providers";
import { TableLoading } from "@oba/ui/sky/page-states";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useDeviceFindings } from "../hooks/use-device-findings";
import { kazanTicketUrl } from "../lib/kazan-ticket-url";
import { DeviceRuleKeySchema, DeviceStatus } from "../schemas";

/**
 * The Mac's open Kazan findings, oldest first: one per device rule it fails,
 * each linking to its ticket in Kazan, where the finding is worked on. The
 * link opens a new tab without handing Kazan a reference to this page. A
 * failed read offers a retry rather than passing for a Mac without findings.
 * Kazan checks enrolled Macs only, so a Mac that is not enrolled and has no
 * findings is never said to pass its rules.
 */
export function DeviceFindings({
  organizationId,
  deviceId,
  status,
}: {
  organizationId: string;
  deviceId: string;
  status: DeviceStatus;
}) {
  const t = useTranslations("devices.findings");
  const { formatDateTime } = useDateFormat();
  const kazanUrl = useRuntimeConfig().appUrls.kazan;
  const {
    data: response,
    isLoading,
    isError,
    refetch,
  } = useDeviceFindings(organizationId, deviceId);
  const findings = response?.data?.openFindings ?? [];

  // A rule key newer than this app has no label yet, so it is shown verbatim.
  const ruleLabel = (ruleKey: string) => {
    const known = DeviceRuleKeySchema.safeParse(ruleKey);
    return known.success ? t(`rules.${known.data}`) : ruleKey;
  };

  const content = () => {
    if (isLoading) return <TableLoading label={t("loading")} />;
    if (isError && !response) return <OrganizationLoadError onRetry={() => void refetch()} />;
    if (findings.length === 0) {
      const emptyKey = status === DeviceStatus.ENROLLED ? "empty" : "notChecked";
      return <p className="text-muted-foreground text-sm">{t(emptyKey)}</p>;
    }
    return (
      <ul className="divide-y divide-dashed text-sm">
        {findings.map((finding) => (
          <li key={finding.ticketKey} className="flex flex-col gap-1 py-2.5 first:pt-0 last:pb-0">
            <a
              href={kazanTicketUrl(kazanUrl, finding.ticketKey)}
              target="_blank"
              rel="noopener noreferrer"
              aria-label={t("openInKazan", { ticket: finding.ticketKey, title: finding.title })}
              className="hover:text-primary inline-flex items-center gap-1.5 font-medium"
            >
              <span>{finding.title}</span>
              <ExternalLink className="text-muted-foreground size-3 shrink-0" aria-hidden />
            </a>
            <div className="text-muted-foreground flex flex-wrap items-center gap-x-3 gap-y-1 text-xs">
              <span className="font-mono">{finding.ticketKey}</span>
              <span>{t("rule", { rule: ruleLabel(finding.ruleKey) })}</span>
              <span>{t("priority", { priority: finding.priority })}</span>
              <span className="font-mono">
                {t("openedAt", { date: formatDateTime(finding.openedAt) })}
              </span>
            </div>
          </li>
        ))}
      </ul>
    );
  };

  return (
    <section className="flex flex-col gap-3" aria-labelledby="device-findings-title">
      <h2 id="device-findings-title" className="text-base font-medium">
        {t("title")}
      </h2>
      {content()}
    </section>
  );
}
