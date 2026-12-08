"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { FormProvider, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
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
import {
  useControl,
  useCreateControl,
  useReloadControl,
  useUpdateControl,
} from "../hooks/use-controls";
import { isControlNotFound } from "../lib/control-errors";
import { ComplianceLoadError } from "./compliance-load-error";
import { ControlPoliciesSection } from "./control-policies-section";
import {
  controlFormDefaults,
  controlFormToRequest,
  controlFormToUpdateRequest,
  deriveControlStatus,
} from "../lib/control-form";
import {
  CONTROL_CATEGORIES,
  CONTROL_NAME_MAX_LENGTH,
  CONTROL_OUTCOMES,
  CONTROL_STATUSES,
  CONTROL_TEXT_MAX_LENGTH,
  CONTROL_WEIGHT_MAX,
  CONTROL_WEIGHT_MIN,
  ControlCategorySchema,
  ControlOutcomeSchema,
  createControlFormSchema,
  type ControlDetailResponse,
  type ControlListResponse,
  type ControlFormInput,
  type ControlFormValues,
} from "../schemas";

interface ControlDialogProps {
  /** The control to edit; absent when a control is added. */
  control?: ControlListResponse;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /**
   * Shows the control to a member, who may read it but not change it: every
   * field is disabled and there is no save.
   */
  readOnly?: boolean;
}

/**
 * Adds or edits a control. Choosing an outcome fills in the status it implies,
 * as the server would derive it; the admin can still pick another status,
 * which the server then keeps.
 *
 * An edit first reads the control's detail, because the list row carries
 * neither the version nor the requirement links, and fills the form from it.
 * The save sends that detail's version and its links unchanged, so a field
 * edit never unlinks a requirement. When someone else saved the control in
 * between, the save is refused, the dialog stays open with the entered
 * values, and the toast's Reload refills the form with the latest detail.
 *
 * Read-only, it shows a member the same fields and the policies that cover
 * the control, which they have no other place to see.
 */
export function ControlDialog({
  control,
  open,
  onOpenChange,
  readOnly = false,
}: ControlDialogProps) {
  const t = useTranslations("compliance");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createControlFormSchema(t), [t]);
  const reloadControl = useReloadControl();
  const controlId = control?.id;
  const detailQuery = useControl(controlId, { enabled: open });
  // The detail the form was filled from, whose version and links the save
  // sends back; unset until the detail of this opening has loaded.
  const [base, setBase] = useState<ControlDetailResponse | undefined>(undefined);
  const form = useForm<ControlFormInput, unknown, ControlFormValues>({
    resolver: zodResolver(schema),
    defaultValues: controlFormDefaults(control),
    mode: "onChange",
  });

  const reloadLatest = useCallback(() => {
    if (!controlId) return;
    void reloadControl(controlId).then(
      (latest) => {
        setBase(latest);
        form.reset(controlFormDefaults(latest));
      },
      (error: unknown) => {
        if (isControlNotFound(error)) {
          toast.error(t("errors.notFound"));
          onOpenChange(false);
          return;
        }
        toast.error(
          error instanceof Error && error.message ? error.message : t("toast.reloadError")
        );
      }
    );
  }, [controlId, reloadControl, form, onOpenChange, t]);

  const createControl = useCreateControl();
  const updateControl = useUpdateControl({ onReload: reloadLatest });
  const isPending = createControl.isPending || updateControl.isPending;
  // An edit cannot be saved before the form holds the detail.
  const isLoadingDetail = Boolean(control) && !base;
  const isDisabled = readOnly || isPending || isLoadingDetail;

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

  // The dialog stays mounted between uses, so each opening starts from the
  // control it was opened for: its row shows at once, the detail follows.
  useEffect(() => {
    if (!open) return;
    setBase(undefined);
    form.reset(controlFormDefaults(control));
  }, [open, control, form]);

  // Fills the form once per opening, from a detail no refetch is still
  // replacing and no failed read left behind, so a later background refetch
  // never overwrites typed values.
  const loadedDetail =
    detailQuery.isFetching || detailQuery.isError ? undefined : detailQuery.data?.data;
  useEffect(() => {
    if (!open || !controlId || base || loadedDetail?.id !== controlId) return;
    setBase(loadedDetail);
    form.reset(controlFormDefaults(loadedDetail));
  }, [open, controlId, base, loadedDetail, form]);

  // A failed request is surfaced by the mutation's error toast; the dialog
  // then stays open with the entered values.
  const onSubmit = (values: ControlFormValues) => {
    if (readOnly) return;
    const onSuccess = () => onOpenChange(false);
    if (control) {
      if (!base) return;
      const data = controlFormToUpdateRequest(values, base);
      updateControl.mutate({ controlId: control.id, data }, { onSuccess });
      return;
    }
    createControl.mutate(controlFormToRequest(values), { onSuccess });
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
            {control
              ? t(readOnly ? "controls.viewTitle" : "controls.editTitle", { key: control.key })
              : t("controls.add")}
          </DialogTitle>
          <DialogDescription>{t("controls.description")}</DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            {control && !base && detailQuery.isError && (
              <ComplianceLoadError
                message={
                  isControlNotFound(detailQuery.error)
                    ? t("errors.notFound")
                    : detailQuery.error.message || t("toast.reloadError")
                }
                isRetrying={detailQuery.isFetching}
                onRetry={() => void detailQuery.refetch()}
              />
            )}
            <TextField
              name="name"
              label={t("controls.fields.name")}
              control={form.control}
              required
              autoComplete="off"
              maxLength={CONTROL_NAME_MAX_LENGTH}
              disabled={isDisabled}
            />

            <TextareaField
              name="description"
              label={t("controls.fields.description")}
              control={form.control}
              rows={3}
              maxLength={CONTROL_TEXT_MAX_LENGTH}
              disabled={isDisabled}
            />

            <TextareaField
              name="expected"
              label={t("controls.fields.expected")}
              description={t("controls.fields.expectedHint")}
              control={form.control}
              required
              rows={3}
              maxLength={CONTROL_TEXT_MAX_LENGTH}
              disabled={isDisabled}
            />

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
              disabled={isDisabled}
            />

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
                      disabled={isDisabled}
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
                        disabled={isDisabled}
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
                disabled={isDisabled}
              />
            </div>

            {control && <ControlPoliciesSection controlId={control.id} />}

            {readOnly ? (
              <DialogFooter>
                <Button type="button" variant="ghost" onClick={() => handleOpenChange(false)}>
                  {t("controls.close")}
                </Button>
              </DialogFooter>
            ) : (
              <DialogFooter>
                <Button
                  type="button"
                  variant="ghost"
                  onClick={() => handleOpenChange(false)}
                  disabled={isPending}
                >
                  {tCommon("cancel")}
                </Button>
                <Button type="submit" disabled={isDisabled || !form.formState.isValid}>
                  {isPending ? tCommon("saving") : tCommon("save")}
                </Button>
              </DialogFooter>
            )}
          </form>
        </FormProvider>
      </DialogContent>
    </Dialog>
  );
}
