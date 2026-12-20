"use client";

import { useId, useState, type ChangeEvent } from "react";
import { useTranslations } from "next-intl";
import { Download, ExternalLink, TriangleAlert, Upload } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@oba/ui/sky/alert";
import { Button } from "@oba/ui/sky/button";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useDownloadApnsRequest, useUploadApnsCertificate } from "../hooks/use-apple-connections";
import { APPLE_PUSH_CERTIFICATES_PORTAL_URL, isAppleUploadTooLarge } from "../lib/apple-errors";
import type { AppleConnection } from "../schemas";

interface ApplePushStepProps {
  organizationId: string;
  connection: AppleConnection;
}

/**
 * Gives the connection its push certificate, through which Ulak wakes a Mac
 * to fetch its commands: the admin downloads a signed request, turns it into
 * a certificate at identity.apple.com and uploads that here. A renewal runs
 * the same steps once a year with the same Apple Account; until the new
 * certificate is uploaded the active one keeps working.
 */
export function ApplePushStep({ organizationId, connection }: ApplePushStepProps) {
  const t = useTranslations("integrations.apple.push");
  const { formatDate } = useDateFormat();
  const inputId = useId();
  const download = useDownloadApnsRequest(organizationId);
  const upload = useUploadApnsCertificate(organizationId);
  const [fileError, setFileError] = useState<string | null>(null);
  const isRenewal = connection.apnsCertificateNotAfter !== null;
  // The API accepts a certificate only for a request it is waiting on.
  const canUpload = connection.apnsRenewalPending && !upload.isPending;

  const handleFile = (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    // Cleared so that choosing the same file again after a refusal sends it again.
    event.target.value = "";
    if (!file) return;
    if (isAppleUploadTooLarge(file)) {
      setFileError(t("fileTooLarge"));
      return;
    }
    setFileError(null);
    upload.mutate({ connectionId: connection.id, file });
  };

  return (
    <section className="flex flex-col gap-4" aria-labelledby="apple-push-title">
      <div className="flex flex-col gap-1">
        <h3 id="apple-push-title" className="text-base font-medium">
          {t("title")}
        </h3>
        <p className="text-muted-foreground text-sm">{t("description")}</p>
        {connection.apnsCertificateNotAfter && (
          <p className="text-muted-foreground text-sm">
            {t("certificateExpires", {
              date: formatDate(connection.apnsCertificateNotAfter),
              topic: connection.apnsTopic ?? "",
            })}
          </p>
        )}
      </div>

      {isRenewal && (
        <Alert>
          <TriangleAlert aria-hidden="true" />
          <AlertTitle>{t("sameAccountTitle")}</AlertTitle>
          <AlertDescription>{t("sameAccountDescription")}</AlertDescription>
        </Alert>
      )}

      <ol className="flex list-decimal flex-col gap-4 pl-5 text-sm">
        <li className="flex flex-col items-start gap-2">
          <span>{t("downloadStep")}</span>
          <Button
            size="sm"
            variant="outline"
            disabled={download.isPending}
            onClick={() => download.mutate(connection.id)}
          >
            <Download aria-hidden="true" />
            {download.isPending ? t("downloading") : isRenewal ? t("renew") : t("download")}
          </Button>
        </li>
        <li className="flex flex-col items-start gap-2">
          <span>{isRenewal ? t("portalRenewStep") : t("portalStep")}</span>
          <a
            href={APPLE_PUSH_CERTIFICATES_PORTAL_URL}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary inline-flex items-center gap-1 underline-offset-4 hover:underline"
          >
            {t("openPortal")}
            <ExternalLink aria-hidden="true" className="size-3.5" />
          </a>
        </li>
        <li className="flex flex-col items-start gap-2">
          <span>{t("uploadStep")}</span>
          <span className="text-muted-foreground">
            {connection.apnsRenewalPending ? t("requestPending") : t("noRequest")}
          </span>
          <input
            id={inputId}
            type="file"
            accept=".pem"
            className="sr-only"
            disabled={!canUpload}
            onChange={handleFile}
          />
          {/* The label opens the hidden file input; while the input is disabled the label does nothing. */}
          <Button size="sm" asChild>
            <label htmlFor={inputId} aria-disabled={!canUpload}>
              <Upload aria-hidden="true" />
              {upload.isPending ? t("uploading") : t("upload")}
            </label>
          </Button>
          {fileError && (
            <span className="text-error" role="alert">
              {fileError}
            </span>
          )}
        </li>
      </ol>
    </section>
  );
}
