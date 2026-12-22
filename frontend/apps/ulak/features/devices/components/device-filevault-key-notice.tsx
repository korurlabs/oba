"use client";

import { useTranslations } from "next-intl";
import { TriangleAlert } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@oba/ui/sky/alert";
import type { DeviceDetail } from "../schemas";

/**
 * Warns when FileVault is on but Ulak holds no recovery key for the Mac,
 * which happens when it was encrypted before enrollment. Without the key an
 * owner can neither reveal nor rotate it, so the notice names the way to get
 * one escrowed. Shows nothing when the key is held, FileVault is off, or the
 * Mac has not reported FileVault yet.
 */
export function DeviceFileVaultKeyNotice({ device }: { device: DeviceDetail }) {
  const t = useTranslations("devices.fileVaultKeyMissing");
  if (device.fileVaultKeyMissing !== true) return null;

  return (
    <Alert>
      <TriangleAlert aria-hidden="true" />
      <AlertTitle>{t("title")}</AlertTitle>
      <AlertDescription>{t("description")}</AlertDescription>
    </Alert>
  );
}
