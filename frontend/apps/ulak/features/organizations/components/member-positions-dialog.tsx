"use client";

import { FormProvider, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useMemo } from "react";
import { useTranslations } from "next-intl";
import { Briefcase } from "lucide-react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { Button } from "@oba/ui/sky/button";
import { SelectField } from "@oba/shared/features/form";
import { memberPositionOptions } from "@oba/shared/features/organizations/lib/member-positions";
import {
  memberPositionsFormSchema,
  type MemberPositionsFormValues,
  type OrganizationMemberRow,
} from "../schemas";
import { toOrganizationMemberUpdateRequest } from "../lib/member-request";
import { POSITIONS_FORM_ERROR_CODES, positionsRefusalOf } from "../lib/member-positions-error";
import { useUpdateMember } from "../hooks/use-organization-members";

interface MemberPositionsDialogProps {
  organizationId: string;
  /** The person whose positions are set; null while the dialog is closed. */
  member: OrganizationMemberRow | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/**
 * Picks the positions a person holds, such as CISO, from the fixed list. The
 * positions belong to their membership of this organization only, so another
 * organization's administrators cannot set them; Kazan shows them next to the
 * owner of a risk and keeps an internal auditor from owning or approving one.
 */
export function MemberPositionsDialog({
  organizationId,
  member,
  open,
  onOpenChange,
}: MemberPositionsDialogProps) {
  const t = useTranslations("organization");
  const tPositions = useTranslations("memberPositions");
  const positionOptions = useMemo(() => memberPositionOptions(tPositions), [tPositions]);
  const updatePosition = useUpdateMember(organizationId, {
    formErrorCodes: POSITIONS_FORM_ERROR_CODES,
  });
  const isPending = updatePosition.isPending;
  // A refusal that no field can show, read from the last save: the caller may
  // not set positions, the member is an agent, or the API could not read the
  // request.
  const refusal = positionsRefusalOf(updatePosition.error);
  const dialogError = refusal?.target === "dialog" ? t(refusal.messageKey) : null;

  const form = useForm<MemberPositionsFormValues>({
    resolver: zodResolver(memberPositionsFormSchema),
    defaultValues: { positions: member?.positions ?? [] },
    mode: "onChange",
  });

  // The dialog stays mounted between openings; each opening starts from the
  // member's current positions and without the refusal of an earlier save.
  const { reset: resetUpdate } = updatePosition;
  useEffect(() => {
    if (open) {
      form.reset({ positions: member?.positions ?? [] });
      resetUpdate();
    }
  }, [open, member, form, resetUpdate]);

  const close = () => {
    form.reset({ positions: [] });
    updatePosition.reset();
    onOpenChange(false);
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing resets the form, which must not happen under a running request.
    if (isPending) return;
    if (!isOpen) {
      close();
      return;
    }
    onOpenChange(isOpen);
  };

  // A refused list is shown on the field, a 400, 403 or an agent as the
  // dialog's error below it: the hook skips its toast for those codes. Every
  // other failure is shown by the hook's toast, and the dialog stays open
  // with the picked positions.
  const showFieldError = (error: Error) => {
    const fieldRefusal = positionsRefusalOf(error);
    if (fieldRefusal?.target === "field") {
      form.setError("positions", { type: "server", message: t(fieldRefusal.messageKey) });
    }
  };

  const onSubmit = (values: MemberPositionsFormValues) => {
    if (!member) return;
    updatePosition.mutate(
      { userId: member.userId, data: toOrganizationMemberUpdateRequest(values) },
      { onSuccess: close, onError: showFieldError }
    );
  };

  const name = member ? `${member.firstName} ${member.lastName}` : "";

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-[440px]">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Briefcase className="text-primary h-5 w-5" />
            {t("members.positionsTitle", { name })}
          </DialogTitle>
          <DialogDescription>{t("members.positionsDescription")}</DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <SelectField
              isMulti
              name="positions"
              label={t("members.positions")}
              placeholder={t("members.positionsPlaceholder")}
              description={t("members.positionsHint")}
              control={form.control}
              options={positionOptions}
              disabled={isPending}
            />

            {dialogError && (
              <p className="text-error text-sm" role="alert">
                {dialogError}
              </p>
            )}

            <DialogFooter>
              <Button
                type="button"
                variant="ghost"
                onClick={() => handleOpenChange(false)}
                disabled={isPending}
              >
                {t("members.cancel")}
              </Button>
              <Button type="submit" disabled={isPending || !form.formState.isValid || !member}>
                {isPending ? t("members.positionsSaving") : t("members.positionsSave")}
              </Button>
            </DialogFooter>
          </form>
        </FormProvider>
      </DialogContent>
    </Dialog>
  );
}
