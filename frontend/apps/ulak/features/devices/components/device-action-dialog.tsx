"use client";

import { useMemo } from "react";
import { FormProvider, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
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
import { TextField, TextareaField } from "@oba/shared/features/form";
import type { DeviceAction } from "../api/device-actions";
import { useDeviceAction } from "../hooks/use-device-actions";
import { deviceActionFormSchema, type DeviceActionFormValues, type DeviceDetail } from "../schemas";

interface DeviceActionDialogProps {
  organizationId: string;
  device: DeviceDetail;
  action: DeviceAction;
  onClose: () => void;
}

/**
 * Confirms a lock, erase or retirement. The owner types the Mac's serial back,
 * so the action cannot hit the wrong Mac, and gives the reason the audit
 * records. A lock may carry a message for the locked screen.
 */
export function DeviceActionDialog({
  organizationId,
  device,
  action,
  onClose,
}: DeviceActionDialogProps) {
  const t = useTranslations("devices.actions");
  const tDevices = useTranslations("devices");
  const schema = useMemo(
    () => deviceActionFormSchema(tDevices, device.serialNumber),
    [tDevices, device.serialNumber]
  );
  const runAction = useDeviceAction(organizationId, device.id, action);
  const isPending = runAction.isPending;

  const form = useForm<DeviceActionFormValues>({
    resolver: zodResolver(schema),
    defaultValues: { serialNumber: "", reason: "", message: "" },
    mode: "onChange",
  });

  // A refused request is shown by the toast of useDeviceAction, and the dialog
  // stays open with what the owner typed.
  const onSubmit = ({ serialNumber, reason, message }: DeviceActionFormValues) => {
    const data =
      action === "lock" && message ? { serialNumber, reason, message } : { serialNumber, reason };
    runAction.mutate(data, { onSuccess: onClose });
  };

  const handleOpenChange = (isOpen: boolean) => {
    if (!isOpen && !isPending) onClose();
  };

  return (
    <Dialog open onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-[480px]">
        <DialogHeader>
          <DialogTitle>{t(`${action}.title`)}</DialogTitle>
          <DialogDescription>
            {t(`${action}.description`, { serial: device.serialNumber })}
          </DialogDescription>
        </DialogHeader>
        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <TextField
              name="serialNumber"
              label={t("serialNumber")}
              control={form.control}
              autoComplete="off"
              required
              disabled={isPending}
            />
            <TextareaField
              name="reason"
              label={t("reason")}
              control={form.control}
              required
              disabled={isPending}
            />
            {action === "lock" && (
              <TextareaField
                name="message"
                label={t("message")}
                control={form.control}
                disabled={isPending}
              />
            )}
            <DialogFooter>
              <Button type="button" variant="ghost" onClick={onClose} disabled={isPending}>
                {t("cancel")}
              </Button>
              <Button
                type="submit"
                variant="destructive"
                disabled={isPending || !form.formState.isValid}
              >
                {isPending ? t("sending") : t(`${action}.confirm`)}
              </Button>
            </DialogFooter>
          </form>
        </FormProvider>
      </DialogContent>
    </Dialog>
  );
}
