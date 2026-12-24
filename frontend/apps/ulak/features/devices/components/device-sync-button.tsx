"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import type { DeviceDetail } from "../schemas";
import { DeviceSyncDialog } from "./device-sync-dialog";

/**
 * Asks the Mac for fresh inventory after a confirmation. It waits for an
 * active enrollment, as the commands reach the Mac through it, and says so
 * beside the button. The dialog is mounted only while it is open.
 */
export function DeviceSyncButton({
  organizationId,
  device,
}: {
  organizationId: string;
  device: DeviceDetail;
}) {
  const t = useTranslations("devices.actions.sync");
  const [isOpen, setIsOpen] = useState(false);
  const isEnrolled = device.activeEnrollment !== null;

  return (
    <div className="flex items-center gap-2">
      {!isEnrolled && <p className="text-muted-foreground text-sm">{t("needsEnrollment")}</p>}
      <Button variant="outline" size="xs" disabled={!isEnrolled} onClick={() => setIsOpen(true)}>
        {t("button")}
      </Button>
      {isOpen && (
        <DeviceSyncDialog
          organizationId={organizationId}
          device={device}
          onClose={() => setIsOpen(false)}
        />
      )}
    </div>
  );
}
