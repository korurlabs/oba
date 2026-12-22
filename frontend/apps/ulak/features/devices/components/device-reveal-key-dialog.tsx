"use client";

import { useMemo } from "react";
import { FormProvider, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { Button } from "@oba/ui/sky/button";
import { TextareaField } from "@oba/shared/features/form";
import { useRevealFileVaultKey } from "../hooks/use-device-actions";
import { deviceRevealFormSchema, type DeviceDetail, type DeviceRevealFormValues } from "../schemas";

interface DeviceRevealKeyDialogProps {
  organizationId: string;
  device: DeviceDetail;
  onClose: () => void;
}

/**
 * Reveals a Mac's FileVault recovery key. The owner first gives the reason the
 * audit records; only the confirmed answer shows the key. The key stays in
 * the mutation alone and is dropped when the dialog closes, so it is never
 * kept in the query cache or shown again without a new, audited reveal.
 */
export function DeviceRevealKeyDialog({
  organizationId,
  device,
  onClose,
}: DeviceRevealKeyDialogProps) {
  const t = useTranslations("devices.actions");
  const tDevices = useTranslations("devices");
  const { formatDateTime } = useDateFormat();
  const schema = useMemo(() => deviceRevealFormSchema(tDevices), [tDevices]);
  const reveal = useRevealFileVaultKey(organizationId, device.id);
  const isPending = reveal.isPending;
  const revealed = reveal.data?.data;

  const form = useForm<DeviceRevealFormValues>({
    resolver: zodResolver(schema),
    defaultValues: { reason: "" },
    mode: "onChange",
  });

  // A refused request is shown by the toast of useRevealFileVaultKey.
  const onSubmit = (values: DeviceRevealFormValues) => reveal.mutate(values);

  const close = () => {
    reveal.reset();
    onClose();
  };

  const handleOpenChange = (isOpen: boolean) => {
    if (!isOpen && !isPending) close();
  };

  return (
    <Dialog open onOpenChange={handleOpenChange}>
      <DialogContent
        className="sm:max-w-[480px]"
        onInteractOutside={(event) => {
          // A click beside the dialog must not throw away the shown key: seeing it
          // again takes a new reveal, which spends one of the five reveals per
          // hour, writes another audit row and emails every owner again.
          if (revealed) event.preventDefault();
        }}
      >
        <DialogHeader>
          <DialogTitle>{t("reveal.title")}</DialogTitle>
          <DialogDescription>
            {t("reveal.description", { serial: device.serialNumber })}
          </DialogDescription>
        </DialogHeader>
        {revealed ? (
          <div className="space-y-4 py-2">
            <div className="flex flex-col gap-1">
              <span className="text-muted-foreground text-sm">{t("reveal.recoveryKey")}</span>
              <code className="bg-muted rounded-md px-3 py-2 font-mono text-sm break-all select-all">
                {revealed.recoveryKey}
              </code>
              <span className="text-muted-foreground text-xs">
                {t("reveal.escrowedAt", { date: formatDateTime(revealed.escrowedAt) })}
              </span>
            </div>
            <DialogFooter>
              <Button type="button" onClick={close}>
                {t("reveal.close")}
              </Button>
            </DialogFooter>
          </div>
        ) : (
          <FormProvider {...form}>
            <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
              <TextareaField
                name="reason"
                label={t("reason")}
                control={form.control}
                required
                disabled={isPending}
              />
              <DialogFooter>
                <Button type="button" variant="ghost" onClick={close} disabled={isPending}>
                  {t("cancel")}
                </Button>
                <Button type="submit" disabled={isPending || !form.formState.isValid}>
                  {isPending ? t("sending") : t("reveal.confirm")}
                </Button>
              </DialogFooter>
            </form>
          </FormProvider>
        )}
      </DialogContent>
    </Dialog>
  );
}
