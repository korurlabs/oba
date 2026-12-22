"use client";

import { useNow, useTranslations } from "next-intl";
import { AlertTriangle } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";

/**
 * An expiry instant as the viewer's calendar day. Once the instant has passed
 * it turns red and says so, because a lapsed expiry of an open ticket is the
 * one row on the Expirations page that needs action now.
 */
export function ExpiresAtLabel({ expiresAt }: { expiresAt: string }) {
  const t = useTranslations("ticket.expiration");
  const { formatDate } = useDateFormat();
  const now = useNow();
  const isExpired = new Date(expiresAt).getTime() <= now.getTime();

  if (!isExpired) {
    return (
      <span className="text-muted-foreground text-xs whitespace-nowrap">{formatDate(expiresAt)}</span>
    );
  }
  return (
    <span className="flex items-center gap-1 text-xs whitespace-nowrap text-red-600 dark:text-red-400">
      <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
      <span>{formatDate(expiresAt)}</span>
      <span>· {t("expired")}</span>
    </span>
  );
}
