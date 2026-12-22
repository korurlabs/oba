"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import type { DeviceAction } from "../api/device-actions";
import type { DeviceDetail } from "../schemas";
import { DeviceActionDialog } from "./device-action-dialog";

const COMMAND_ACTIONS: DeviceAction[] = ["lock", "erase", "retire"];

/**
 * The owner's actions on a Mac. Lock, erase and retire reach the Mac through
 * its active enrollment, so they wait for one. A dialog is mounted only while
 * it is open, so nothing typed outlives it.
 */
export function DeviceActions({
  organizationId,
  device,
}: {
  organizationId: string;
  device: DeviceDetail;
}) {
  const t = useTranslations("devices.actions");
  const [openAction, setOpenAction] = useState<DeviceAction | null>(null);
  const isEnrolled = device.activeEnrollment !== null;
  const close = () => setOpenAction(null);

  return (
    <section className="flex flex-col gap-3" aria-labelledby="device-actions-title">
      <h2 id="device-actions-title" className="text-base font-medium">
        {t("title")}
      </h2>
      <div className="flex flex-wrap gap-2">
        {COMMAND_ACTIONS.map((action) => (
          <Button
            key={action}
            variant="outline"
            size="sm"
            disabled={!isEnrolled}
            onClick={() => setOpenAction(action)}
          >
            {t(`${action}.button`)}
          </Button>
        ))}
      </div>
      {!isEnrolled && <p className="text-muted-foreground text-sm">{t("needsEnrollment")}</p>}
      {openAction && (
        <DeviceActionDialog
          organizationId={organizationId}
          device={device}
          action={openAction}
          onClose={close}
        />
      )}
    </section>
  );
}
