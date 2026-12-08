"use client";

import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { isApiError } from "@oba/shared/api/axios";
import { Button } from "@oba/ui/sky/button";
import { useCanOpenApp } from "../hooks/use-can-open-app";
import { useComplianceSettings, useKazanSettings } from "../hooks/use-kazan-settings";
import { ACCESS_HREF, SETTINGS_HREF_OF } from "../lib/app-catalog";
import { APP_ACCESS_DENIED } from "../schemas";

interface KazanSettingsSummaryProps {
  organizationId: string;
  /**
   * Whether to lead to the Access page when the viewer cannot open Kazan.
   * Left out when the card already does so, because Kazan is not granted.
   */
  showAccessLink: boolean;
}

/**
 * Kazan's settings on its overview card, the vulnerability, control and policy
 * key prefixes, with the way to change them. The
 * Kazan API checks the viewer's own access, so a viewer who cannot open Kazan
 * gets no request and is sent to the Access page instead; a load failure
 * stays inside this card, so the other apps' cards remain usable.
 */
export function KazanSettingsSummary({
  organizationId,
  showAccessLink,
}: KazanSettingsSummaryProps) {
  const t = useTranslations("appSettings");
  const canOpenKazan = useCanOpenApp(organizationId, "KAZAN");
  const vulnerability = useKazanSettings(organizationId, canOpenKazan);
  const compliance = useComplianceSettings(organizationId, canOpenKazan);
  const { data } = vulnerability;
  const isPending = vulnerability.isPending || compliance.isPending;
  const vulnerabilityFailed = vulnerability.isError && !vulnerability.data;
  const complianceFailed = compliance.isError && !compliance.data;
  const refetch = () => {
    if (vulnerabilityFailed) void vulnerability.refetch();
    if (complianceFailed) void compliance.refetch();
  };

  if (
    !canOpenKazan ||
    isApiError(vulnerability.error, APP_ACCESS_DENIED) ||
    isApiError(compliance.error, APP_ACCESS_DENIED)
  ) {
    return (
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-muted-foreground text-sm">{t("noAccess.description")}</p>
        {showAccessLink && (
          <Button asChild variant="outline" size="sm">
            <Link href={ACCESS_HREF}>{t("overview.grantAccess")}</Link>
          </Button>
        )}
      </div>
    );
  }

  if (isPending) {
    return <p className="text-muted-foreground text-sm">{t("loadingSettings")}</p>;
  }

  if (vulnerabilityFailed || complianceFailed) {
    return (
      <div role="alert" className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm">{t("loadError")}</p>
        <Button variant="outline" size="sm" onClick={refetch}>
          {t("retry")}
        </Button>
      </div>
    );
  }

  return (
    <div className="flex flex-wrap items-center justify-between gap-3">
      <div className="flex flex-col gap-1">
        <p className="text-sm">
          <span className="text-muted-foreground">{t("kazan.vulnerabilityKeyPrefix")}: </span>
          <span className="font-mono">{data?.data?.vulnerabilityKeyPrefix}</span>
        </p>
        <p className="text-sm">
          <span className="text-muted-foreground">{t("kazan.controlKeyPrefix")}: </span>
          <span className="font-mono">{compliance.data?.data?.controlKeyPrefix}</span>
        </p>
        <p className="text-sm">
          <span className="text-muted-foreground">{t("kazan.policyKeyPrefix")}: </span>
          <span className="font-mono">{compliance.data?.data?.policyKeyPrefix}</span>
        </p>
      </div>
      <Button asChild variant="outline" size="sm">
        <Link href={SETTINGS_HREF_OF.kazan ?? ""}>{t("overview.openSettings")}</Link>
      </Button>
    </div>
  );
}
