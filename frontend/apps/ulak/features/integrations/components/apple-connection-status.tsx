"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { isKnownAppleError } from "../lib/apple-errors";
import type { AppleConnection } from "../schemas";

/** The expiries shown, in setup order; each key names its label under `integrations.apple.expiries`. */
const EXPIRY_FIELDS = [
  "abmCertificateNotAfter",
  "abmTokenNotAfter",
  "apnsCertificateNotAfter",
  "deviceCaNotAfter",
  "profileSigningNotAfter",
  "filevaultEscrowNotAfter",
] as const satisfies readonly (keyof AppleConnection)[];

/**
 * The connection's status, the reason of the last failed check and the expiry
 * of every credential it holds, each in the viewer's time zone. A token or
 * push certificate not uploaded yet has no expiry and says so.
 */
export function AppleConnectionStatusSection({ connection }: { connection: AppleConnection }) {
  const t = useTranslations("integrations.apple");
  const { formatDate, formatDateTime } = useDateFormat();

  return (
    <section className="flex flex-col gap-3" aria-labelledby="apple-status-title">
      <h3 id="apple-status-title" className="text-base font-medium">
        {t("statusTitle")}
      </h3>
      <dl className="grid grid-cols-[max-content_1fr] gap-x-4 gap-y-2 text-sm">
        <dt className="text-muted-foreground">{t("status")}</dt>
        <dd>{t(`statuses.${connection.status}`)}</dd>
        <dt className="text-muted-foreground">{t("lastVerifiedAt")}</dt>
        <dd>
          {connection.lastVerifiedAt ? formatDateTime(connection.lastVerifiedAt) : t("never")}
        </dd>
        <dt className="text-muted-foreground">{t("lastError")}</dt>
        <dd>
          <AppleLastError lastError={connection.lastError} />
        </dd>
        {EXPIRY_FIELDS.map((field) => {
          const value = connection[field];
          return [
            <dt key={`${field}-label`} className="text-muted-foreground">
              {t(`expiries.${field}`)}
            </dt>,
            <dd key={field}>{value ? formatDate(value) : t("notUploaded")}</dd>,
          ];
        })}
      </dl>
    </section>
  );
}

/**
 * The reason of the last failed check in words. The API stores only a code,
 * never Apple's message: a known code has its own sentence and an unknown one
 * is named as it is.
 */
function AppleLastError({ lastError }: { lastError: string | null }) {
  const t = useTranslations("integrations.apple");
  const code = lastError?.trim();
  if (!code) return <span className="text-muted-foreground">{t("noError")}</span>;
  return (
    <span role="status">
      {isKnownAppleError(code) ? t(`errors.${code}`) : t("unknownError", { code })}
    </span>
  );
}
