"use client";

import { useEffect, useMemo } from "react";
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
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { FormControl, FormField, FormItem, FormLabel, FormMessage } from "@/components/ui/form";
import {
  SelectFieldStandalone,
  SelectField,
  TextField,
  TextareaField,
  type SelectOption,
} from "@oba/shared/features/form";
import { useCreateControl, useUpdateControl } from "../hooks/use-controls";
import {
  controlFormDefaults,
  controlFormToRequest,
  deriveControlStatus,
} from "../lib/control-form";
import {
  CONTROL_CATEGORIES,
  CONTROL_NAME_MAX_LENGTH,
  CONTROL_OUTCOMES,
  CONTROL_SORT_ORDER_MAX,
  CONTROL_SORT_ORDER_MIN,
  CONTROL_STATUSES,
  CONTROL_TEXT_MAX_LENGTH,
  CONTROL_WEIGHT_MAX,
  CONTROL_WEIGHT_MIN,
  ControlCategorySchema,
  ControlOutcomeSchema,
  createControlFormSchema,
  type Control,
  type ControlFormInput,
  type ControlFormValues,
} from "../schemas";

interface ControlDialogProps {
  /** The control to edit; absent when a control is added. */
  control?: Control;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/**
 * Adds or edits a control. Choosing an outcome fills in the status it implies,
 * as the server would derive it; the admin can still pick another status,
 * which the server then keeps.
 */
export function ControlDialog({ control, open, onOpenChange }: ControlDialogProps) {
  const t = useTranslations("compliance");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createControlFormSchema(t), [t]);
  const createControl = useCreateControl();
  const updateControl = useUpdateControl();
  const isPending = createControl.isPending || updateControl.isPending;

  const categoryOptions = useMemo(
    (): SelectOption[] =>
      CONTROL_CATEGORIES.map((category) => ({
        value: category,
        label: t(`categories.${category}`),
      })),
    [t]
  );
  const outcomeOptions = useMemo(
    (): SelectOption[] =>
      CONTROL_OUTCOMES.map((outcome) => ({ value: outcome, label: t(`outcomes.${outcome}`) })),
    [t]
  );
  const statusOptions = useMemo(
    (): SelectOption[] =>
      CONTROL_STATUSES.map((status) => ({ value: status, label: t(`statuses.${status}`) })),
    [t]
  );

  const form = useForm<ControlFormInput, unknown, ControlFormValues>({
    resolver: zodResolver(schema),
    defaultValues: controlFormDefaults(control),
    mode: "onChange",
  });

  // The dialog stays mounted between uses, so each opening starts from the
  // control it was opened for.
  useEffect(() => {
    if (open) form.reset(controlFormDefaults(control));
  }, [open, control, form]);

  // A failed request is surfaced by the mutation's error toast; the dialog
  // then stays open with the entered values.
  const onSubmit = (values: ControlFormValues) => {
    const data = controlFormToRequest(values);
    const onSuccess = () => onOpenChange(false);
    if (control) {
      updateControl.mutate({ controlId: control.id, data }, { onSuccess });
      return;
    }
    createControl.mutate(data, { onSuccess });
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[640px]">
        <DialogHeader>
          {/* No icon: the title then leads with Kazan's bow and arrow, as the other form dialogs. */}
          <DialogTitle>
            {control ? t("controls.editTitle", { key: control.key }) : t("controls.add")}
          </DialogTitle>
          <DialogDescription>{t("controls.description")}</DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <TextField
              name="name"
              label={t("controls.fields.name")}
              control={form.control}
              required
              autoComplete="off"
              maxLength={CONTROL_NAME_MAX_LENGTH}
              disabled={isPending}
            />

            <TextareaField
              name="description"
              label={t("controls.fields.description")}
              control={form.control}
              rows={3}
              maxLength={CONTROL_TEXT_MAX_LENGTH}
              disabled={isPending}
            />

            <TextareaField
              name="expected"
              label={t("controls.fields.expected")}
              description={t("controls.fields.expectedHint")}
              control={form.control}
              required
              rows={3}
              maxLength={CONTROL_TEXT_MAX_LENGTH}
              disabled={isPending}
            />

            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                name="weight"
                type="number"
                label={t("controls.fields.weight")}
                description={t("controls.fields.weightHint")}
                control={form.control}
                required
                min={CONTROL_WEIGHT_MIN}
                max={CONTROL_WEIGHT_MAX}
                step={1}
                disabled={isPending}
              />
              <TextField
                name="sortOrder"
                type="number"
                label={t("controls.fields.sortOrder")}
                description={t("controls.fields.sortOrderHint")}
                control={form.control}
                min={CONTROL_SORT_ORDER_MIN}
                max={CONTROL_SORT_ORDER_MAX}
                step={1}
                disabled={isPending}
              />
            </div>

            {/* The select holds "" for no choice, the form holds null for no category. */}
            <FormField
              control={form.control}
              name="category"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>{t("controls.fields.category")}</FormLabel>
                  <FormControl>
                    <SelectFieldStandalone
                      value={field.value ?? ""}
                      onValueChange={(value) => {
                        const parsed = ControlCategorySchema.safeParse(value);
                        field.onChange(parsed.success ? parsed.data : null);
                      }}
                      options={categoryOptions}
                      placeholder={t("controls.fields.categoryPlaceholder")}
                      clearable
                      disabled={isPending}
                    />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <div className="grid gap-4 sm:grid-cols-2">
              {/* A new outcome fills in the status it implies. */}
              <FormField
                control={form.control}
                name="outcome"
                render={({ field }) => (
                  <FormItem>
                    <div className="flex items-center gap-1 leading-5">
                      <FormLabel>{t("controls.fields.outcome")}</FormLabel>
                      <span className="text-destructive text-sm">*</span>
                    </div>
                    <FormControl>
                      <SelectFieldStandalone
                        value={field.value}
                        onValueChange={(value) => {
                          const parsed = ControlOutcomeSchema.safeParse(value);
                          if (!parsed.success) return;
                          field.onChange(parsed.data);
                          form.setValue("status", deriveControlStatus(parsed.data), {
                            shouldValidate: true,
                            shouldDirty: true,
                          });
                        }}
                        options={outcomeOptions}
                        placeholder={t("controls.fields.outcomePlaceholder")}
                        disabled={isPending}
                      />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />

              <SelectField
                name="status"
                label={t("controls.fields.status")}
                description={t("controls.fields.statusHint")}
                control={form.control}
                required
                options={statusOptions}
                disabled={isPending}
              />
            </div>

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
