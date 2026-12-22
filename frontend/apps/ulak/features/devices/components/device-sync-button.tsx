"use client";

import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { useSyncDevice } from "../hooks/use-device-actions";
import type { DeviceDetail } from "../schemas";

/**
 * Asks the Mac for fresh inventory. It only queues read commands, so it needs
 * no confirmation; it waits for an active enrollment, as the commands reach
 * the Mac through it.
 */
export function DeviceSyncButton({
  organizationId,
  device,
}: {
  organizationId: string;
  device: DeviceDetail;
}) {
  const t = useTranslations("devices.actions.sync");
  const sync = useSyncDevice(organizationId, device.id);
  const isEnrolled = device.activeEnrollment !== null;

  return (
    <Button
      variant="outline"
      size="xs"
      disabled={!isEnrolled || sync.isPending}
      title={isEnrolled ? undefined : t("needsEnrollment")}
      onClick={() => sync.mutate()}
    >
      {sync.isPending ? t("sending") : t("button")}
    </Button>
  );
}
