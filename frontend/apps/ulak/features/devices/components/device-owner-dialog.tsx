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
import { SelectField, type SelectOption } from "@oba/shared/features/form";
import { useOrganizationMembers } from "@/features/organizations/hooks/use-organization-members";
import { useAssignDeviceOwner } from "../hooks/use-device";
import { deviceOwnerFormSchema, type DeviceDetail, type DeviceOwnerFormValues } from "../schemas";

interface DeviceOwnerDialogProps {
  organizationId: string;
  device: DeviceDetail;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/**
 * Assigns the person who uses a Mac. Only active members are offered, as the
 * API accepts no one else. The current owner is chosen at first, else the
 * member whose email the Mac reports, so confirming a suggestion takes one
 * click; it is never assigned without that click.
 */
export function DeviceOwnerDialog({
  organizationId,
  device,
  open,
  onOpenChange,
}: DeviceOwnerDialogProps) {
  const t = useTranslations("devices.detail");
  const tDevices = useTranslations("devices");
  const schema = useMemo(() => deviceOwnerFormSchema(tDevices), [tDevices]);
  const assignOwner = useAssignDeviceOwner(organizationId, device.id);
  const isPending = assignOwner.isPending;
  const {
    data: membersResponse,
    isLoading: isMembersLoading,
    isError: isMembersError,
  } = useOrganizationMembers(organizationId);

  const activeMembers = useMemo(
    () => (membersResponse?.data ?? []).filter((member) => member.status === "ACTIVE"),
    [membersResponse]
  );
  const memberOptions = useMemo<SelectOption[]>(
    () =>
      activeMembers.map((member) => ({
        value: member.userId,
        label: `${member.firstName} ${member.lastName} (${member.email})`,
      })),
    [activeMembers]
  );
  const suggestedEmail = device.suggestedOwnerEmail?.toLowerCase();
  const initialOwnerId =
    device.owner?.id ??
    activeMembers.find((member) => member.email?.toLowerCase() === suggestedEmail)?.userId ??
    "";

  const form = useForm<DeviceOwnerFormValues>({
    resolver: zodResolver(schema),
    values: { ownerUserId: initialOwnerId },
    mode: "onChange",
  });

  // A refused request is shown by the toast of useAssignDeviceOwner, and the
  // dialog stays open with the chosen member.
  const onSubmit = (values: DeviceOwnerFormValues) => {
    assignOwner.mutate(values, { onSuccess: () => onOpenChange(false) });
  };

  const handleOpenChange = (isOpen: boolean) => {
    if (isPending) return;
    onOpenChange(isOpen);
  };

  const placeholder = isMembersError
    ? t("membersLoadError")
    : memberOptions.length === 0 && !isMembersLoading
      ? t("noMembers")
      : t("ownerPlaceholder");

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-[440px]">
        <DialogHeader>
          <DialogTitle>{t("ownerTitle")}</DialogTitle>
          <DialogDescription>
            {t("ownerDescription", { serial: device.serialNumber })}
          </DialogDescription>
        </DialogHeader>
        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <SelectField
              name="ownerUserId"
              label={t("owner")}
              placeholder={placeholder}
              control={form.control}
              options={memberOptions}
              isLoading={isMembersLoading}
              required
              disabled={isPending || isMembersError}
            />
            <DialogFooter>
              <Button
                type="button"
                variant="ghost"
                onClick={() => handleOpenChange(false)}
                disabled={isPending}
              >
                {t("cancel")}
              </Button>
              <Button type="submit" disabled={isPending || !form.formState.isValid}>
                {isPending ? t("saving") : t("save")}
              </Button>
            </DialogFooter>
          </form>
        </FormProvider>
      </DialogContent>
    </Dialog>
  );
}
