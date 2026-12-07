"use client";

import { useEffect, useMemo } from "react";
import { FormProvider, useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { FormControl, FormField, FormItem, FormLabel, FormMessage } from "@/components/ui/form";
import { Label } from "@/components/ui/label";
import { RadioGroup, RadioGroupItem } from "@/components/ui/radio-group";
import { TextareaField } from "@oba/shared/features/form";
import { useSetRequirementApplicability } from "../hooks/use-statement-of-applicability";
import { applicabilityFormDefaults, applicabilityFormToRequest } from "../lib/applicability-form";
import {
  JUSTIFICATION_MAX_LENGTH,
  createApplicabilityFormSchema,
  type ApplicabilityFormInput,
  type ApplicabilityFormValues,
  type RequirementListResponse,
} from "../schemas";

interface ApplicabilityDialogProps {
  /** The requirement to decide on; kept after closing so the closing animation still shows it. */
  requirement?: RequirementListResponse;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/**
 * Sets whether a requirement applies to the organization. ISO 27001 asks for
 * the reasons behind both choices: excluding a requirement needs a
 * justification, while the reason for including one is optional. Both use the
 * one justification field, so switching the choice keeps what was typed.
 */
export function ApplicabilityDialog({ requirement, open, onOpenChange }: ApplicabilityDialogProps) {
  const t = useTranslations("compliance");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createApplicabilityFormSchema(t), [t]);
  const save = useSetRequirementApplicability();
  const isPending = save.isPending;

  const form = useForm<ApplicabilityFormInput, unknown, ApplicabilityFormValues>({
    resolver: zodResolver(schema),
    defaultValues: applicabilityFormDefaults(requirement),
    mode: "onChange",
  });
  const applicable = useWatch({ control: form.control, name: "applicable" });

  // The dialog stays mounted between uses, so each opening starts from its requirement.
  useEffect(() => {
    if (open) form.reset(applicabilityFormDefaults(requirement));
  }, [open, requirement, form]);

  // A failed save is reported by the mutation's toast; the dialog stays open with the input.
  const onSubmit = (values: ApplicabilityFormValues) => {
    if (!requirement) return;
    save.mutate(
      { requirementId: requirement.id, data: applicabilityFormToRequest(values) },
      { onSuccess: () => onOpenChange(false) }
    );
  };

  const handleOpenChange = (isOpen: boolean) => {
    if (isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[560px]">
        <DialogHeader>
          <DialogTitle>
            {requirement
              ? t("soa.dialog.title", { code: requirement.code })
              : t("soa.dialog.titleEmpty")}
          </DialogTitle>
          <DialogDescription lang={requirement ? "en" : undefined}>
            {requirement?.title ?? t("soa.dialog.description")}
          </DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <FormField
              control={form.control}
              name="applicable"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>{t("soa.dialog.applicable")}</FormLabel>
                  <FormControl>
                    <RadioGroup
                      value={field.value}
                      onValueChange={(value) => {
                        field.onChange(value);
                        void form.trigger("justification");
                      }}
                      disabled={isPending}
                      className="flex gap-6"
                    >
                      <div className="flex items-center gap-2">
                        <RadioGroupItem value="yes" id="applicability-yes" />
                        <Label htmlFor="applicability-yes">{t("soa.applicable.yes")}</Label>
                      </div>
                      <div className="flex items-center gap-2">
                        <RadioGroupItem value="no" id="applicability-no" />
                        <Label htmlFor="applicability-no">{t("soa.applicable.no")}</Label>
                      </div>
                    </RadioGroup>
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <TextareaField
              name="justification"
              label={
                applicable === "no"
                  ? t("soa.dialog.justification")
                  : t("soa.dialog.inclusionReason")
              }
              description={
                applicable === "no"
                  ? t("soa.dialog.justificationRequiredHint")
                  : t("soa.dialog.justificationOptionalHint")
              }
              control={form.control}
              required={applicable === "no"}
              rows={4}
              maxLength={JUSTIFICATION_MAX_LENGTH}
              disabled={isPending}
            />

            <DialogFooter>
              <Button
                type="button"
                variant="ghost"
                onClick={() => handleOpenChange(false)}
                disabled={isPending}
              >
                {tCommon("cancel")}
              </Button>
              <Button type="submit" disabled={isPending || !form.formState.isValid}>
                {isPending ? tCommon("saving") : tCommon("save")}
              </Button>
            </DialogFooter>
          </form>
        </FormProvider>
      </DialogContent>
    </Dialog>
  );
}
