"use client";

import { useId, useState, type ChangeEvent } from "react";
import { useTranslations } from "next-intl";
import { Download, Upload } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useDownloadAbmCertificate, useUploadAbmToken } from "../hooks/use-apple-connections";
import { isAppleUploadTooLarge } from "../lib/apple-errors";
import type { AppleConnection } from "../schemas";

interface AppleBusinessStepProps {
  organizationId: string;
  connection: AppleConnection;
}

/**
 * Links the connection to Apple Business: the admin downloads the public
 * certificate, adds it to an MDM server in Apple Business with the Macs
 * assigned, and uploads the server token Apple Business gives back. A renewal
 * uploads a new token the same way; the certificate stays.
 */
export function AppleBusinessStep({ organizationId, connection }: AppleBusinessStepProps) {
  const t = useTranslations("integrations.apple.business");
  const { formatDate } = useDateFormat();
  const inputId = useId();
  const download = useDownloadAbmCertificate(organizationId);
  const upload = useUploadAbmToken(organizationId);
  const [fileError, setFileError] = useState<string | null>(null);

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
    <section className="flex flex-col gap-4" aria-labelledby="apple-business-title">
      <div className="flex flex-col gap-1">
        <h3 id="apple-business-title" className="text-base font-medium">
          {t("title")}
        </h3>
        <p className="text-muted-foreground text-sm">{t("description")}</p>
      </div>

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
            {download.isPending ? t("downloading") : t("download")}
          </Button>
        </li>
        <li className="flex flex-col items-start gap-2">
          <span>{t("uploadStep")}</span>
          <span className="text-muted-foreground">
            {connection.abmTokenNotAfter
              ? t("tokenExpires", { date: formatDate(connection.abmTokenNotAfter) })
              : t("noToken")}
          </span>
          {connection.abmTokenNotAfter && (
            <span className="text-muted-foreground">{t("renewHint")}</span>
          )}
          <input
            id={inputId}
            type="file"
            accept=".p7m"
            className="sr-only"
            disabled={upload.isPending}
            onChange={handleFile}
          />
          {/* The label opens the hidden file input; while an upload runs the input is disabled, so the label does nothing. */}
          <Button size="sm" asChild>
            <label htmlFor={inputId} aria-disabled={upload.isPending}>
              <Upload aria-hidden="true" />
              {upload.isPending
                ? t("uploading")
                : connection.abmTokenNotAfter
                  ? t("renew")
                  : t("upload")}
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
