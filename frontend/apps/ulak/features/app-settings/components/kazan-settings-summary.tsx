"use client";

import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { useCanOpenApp } from "../hooks/use-can-open-app";
import { useKeyPrefixes } from "../hooks/use-key-prefixes";
import { ACCESS_HREF, SETTINGS_HREF_OF } from "../lib/app-catalog";
import { prefixOf } from "../lib/key-prefixes";
import { KeySequenceKind } from "../schemas";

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
 * key prefixes, with the way to change them. They are shown only to a viewer
 * who can open Kazan; anyone else gets no request and is sent to the Access
 * page instead. A load failure stays inside this card, so the other apps'
 * cards remain usable.
 */
export function KazanSettingsSummary({
  organizationId,
  showAccessLink,
}: KazanSettingsSummaryProps) {
  const t = useTranslations("appSettings");
  const canOpenKazan = useCanOpenApp(organizationId, "KAZAN");
  const { data, isPending, isError, refetch } = useKeyPrefixes(organizationId, canOpenKazan);
  const prefixes = data?.data;

  if (!canOpenKazan) {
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

  if (isError && !data) {
    return (
      <div role="alert" className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm">{t("loadError")}</p>
        <Button variant="outline" size="sm" onClick={() => void refetch()}>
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
          <span className="font-mono">{prefixOf(prefixes, KeySequenceKind.VULNERABILITY)}</span>
        </p>
        <p className="text-sm">
          <span className="text-muted-foreground">{t("kazan.controlKeyPrefix")}: </span>
          <span className="font-mono">{prefixOf(prefixes, KeySequenceKind.CONTROL)}</span>
        </p>
        <p className="text-sm">
          <span className="text-muted-foreground">{t("kazan.policyKeyPrefix")}: </span>
          <span className="font-mono">{prefixOf(prefixes, KeySequenceKind.POLICY)}</span>
        </p>
      </div>
      <Button asChild variant="outline" size="sm">
        <Link href={SETTINGS_HREF_OF.kazan ?? ""}>{t("overview.openSettings")}</Link>
      </Button>
    </div>
  );
}
