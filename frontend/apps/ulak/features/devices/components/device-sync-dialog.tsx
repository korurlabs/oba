"use client";

import { useTranslations } from "next-intl";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { Button } from "@oba/ui/sky/button";
import { useSyncDevice } from "../hooks/use-device-actions";
import type { DeviceDetail } from "../schemas";

interface DeviceSyncDialogProps {
  organizationId: string;
  device: DeviceDetail;
  onClose: () => void;
}

/**
 * Confirms a request for fresh inventory. It only queues read commands, so it
 * asks for neither the serial nor a reason; it says what the Mac is asked for.
 */
export function DeviceSyncDialog({ organizationId, device, onClose }: DeviceSyncDialogProps) {
  const t = useTranslations("devices.actions");
  const sync = useSyncDevice(organizationId, device.id);
  const isPending = sync.isPending;

  // A refused request is shown by the toast of useSyncDevice, and the dialog
  // stays open so the owner can try again or cancel.
  const confirm = () => sync.mutate(undefined, { onSuccess: onClose });

  const handleOpenChange = (isOpen: boolean) => {
    if (!isOpen && !isPending) onClose();
  };

  return (
    <Dialog open onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-[480px]">
        <DialogHeader>
          <DialogTitle>{t("sync.title")}</DialogTitle>
          <DialogDescription>
            {t("sync.description", { serial: device.serialNumber })}
          </DialogDescription>
        </DialogHeader>
        <DialogFooter>
          <Button type="button" variant="ghost" onClick={onClose} disabled={isPending}>
            {t("cancel")}
          </Button>
          <Button type="button" onClick={confirm} disabled={isPending}>
            {isPending ? t("sync.sending") : t("sync.confirm")}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
