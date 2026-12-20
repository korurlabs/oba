"use client";

import { useTranslations } from "next-intl";
import { TriangleAlert } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@oba/ui/sky/alert";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { useAppleConnections } from "@/features/integrations/hooks/use-apple-connections";
import type { AppleConnection } from "@/features/integrations/schemas";
import { findEndingAppleCredentials } from "../lib/apple-credential-expiry";

/**
 * Warns above the device list when a credential of the organization's Apple
 * connection ends within 30 days or has ended, because an ended push
 * certificate or server token silently cuts every Mac off. Shows nothing
 * without a connection, while it loads, or when it cannot be read: the list
 * below stays usable and the Integrations page shows the connection itself.
 */
export function AppleCredentialBanner({ organizationId }: { organizationId: string }) {
  const { data } = useAppleConnections(organizationId);
  const connection = data?.data?.[0];
  if (!connection) return null;
  return <AppleCredentialBannerContent connection={connection} now={new Date()} />;
}

export function AppleCredentialBannerContent({
  connection,
  now,
}: {
  connection: AppleConnection;
  now: Date;
}) {
  const t = useTranslations("devices.appleCredentials");
  const { formatDate } = useDateFormat();

  const ending = findEndingAppleCredentials(connection, now);
  if (ending.length === 0) return null;
  const anyEnded = ending.some((credential) => credential.ended);

  return (
    <Alert variant={anyEnded ? "destructive" : "default"}>
      <TriangleAlert aria-hidden="true" />
      <AlertTitle>{anyEnded ? t("endedTitle") : t("endingTitle")}</AlertTitle>
      <AlertDescription>
        <ul className="flex flex-col gap-1">
          {ending.map((credential) => (
            <li key={credential.field}>
              {t(credential.ended ? "ended" : "ending", {
                credential: t(`names.${credential.field}`),
                date: formatDate(credential.notAfter),
              })}
            </li>
          ))}
        </ul>
        <Link href="/integrations/apple" className="font-medium underline">
          {t("renewLink")}
        </Link>
      </AlertDescription>
    </Alert>
  );
}
