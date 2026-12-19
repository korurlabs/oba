"use client";

import { useEffect, useMemo } from "react";
import { FormProvider, useFieldArray, useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { ArrowDown, ArrowUp, Plus, Trash2 } from "lucide-react";
import {
  SelectField,
  TextField,
  TextareaField,
  type SelectOption,
} from "@oba/shared/features/form";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { PickerLoadError } from "@/features/compliance/components/picker-load-error";
import { useAssetPicker } from "@/features/compliance/hooks/use-asset-picker";
import { useControls } from "@/features/compliance/hooks/use-controls";
import { assetOption } from "@/features/compliance/lib/asset-inventory";
import { AssetStatus } from "@/features/compliance/schemas";
import { useCreateRunbook, useUpdateRunbook } from "../hooks/use-runbooks";
import { refusedRunbookLinks } from "../lib/runbook-errors";
import { emptyRunbookStep, runbookFormDefaults, runbookFormToRequest } from "../lib/runbook-form";
import {
  RUNBOOK_DESCRIPTION_MAX_LENGTH,
  RUNBOOK_STEPS_MAX,
  RUNBOOK_STEPS_MIN,
  RUNBOOK_STEP_COMMAND_MAX_LENGTH,
  RUNBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH,
  RUNBOOK_STEP_INSTRUCTIONS_MAX_LENGTH,
  RUNBOOK_STEP_TITLE_MAX_LENGTH,
  RUNBOOK_TITLE_MAX_LENGTH,
  createRunbookFormSchema,
  type Runbook,
  type RunbookFormInput,
  type RunbookFormValues,
} from "../schemas";
import { CARD_SURFACE_CLASS } from "@/lib/card-surface";
import { cn } from "@/lib/utils";

interface RunbookDialogProps {
  /** The runbook to edit; absent when one is written. */
  runbook?: Runbook;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Called with the stored runbook once the server has saved it. */
  onSaved?: (runbook: Runbook) => void;
}

/** The label of each picked id, or the id itself when no option names it. */
function labelsOf(ids: readonly string[], options: readonly SelectOption[]): string {
  const labelById = new Map<string, string>();
  for (const option of options) labelById.set(option.value, String(option.label));
  return ids.map((id) => labelById.get(id) ?? id).join(", ");
}

/**
 * Writes or edits a runbook: its title, its description, its steps in the
 * order they are worked, and the controls it implements and the inventory
 * assets it acts on, both optional. A runbook holds 1 to 50 steps, so the last step
 * cannot be removed and no step can be added past the fiftieth. The key is
 * given by the server on create and never changes, so the edit title names it.
 * An edit sends the version it was opened on; if someone else saved the
 * runbook meanwhile, the server refuses it and the error toast says so.
 * Controls and assets the server refuses (deleted meanwhile, retired, or of
 * another organization) are named under their picker.
 */
export function RunbookDialog({ runbook, open, onOpenChange, onSaved }: RunbookDialogProps) {
  const t = useTranslations("runbooks");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createRunbookFormSchema(t), [t]);
  const createRunbook = useCreateRunbook();
  const updateRunbook = useUpdateRunbook();
  const isPending = createRunbook.isPending || updateRunbook.isPending;

  const form = useForm<RunbookFormInput, unknown, RunbookFormValues>({
    resolver: zodResolver(schema),
    defaultValues: runbookFormDefaults(runbook),
    mode: "onChange",
  });
  const { fields, append, remove, swap } = useFieldArray({
    control: form.control,
    name: "steps",
    keyName: "fieldKey",
  });

  // The pickers read only while the dialog is open. The stored links keep
  // their labels before the lists load, and a linked asset retired since
  // stays shown although the picker offers only active ones.
  const controlsQuery = useControls(undefined, { enabled: open });
  const controlOptions = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    const controls = [...(runbook?.controls ?? []), ...(controlsQuery.data?.data ?? [])];
    for (const control of controls) {
      byId.set(control.id, { value: control.id, label: `${control.key} · ${control.name}` });
    }
    return [...byId.values()];
  }, [runbook?.controls, controlsQuery.data?.data]);
  const assetIds = useWatch({ control: form.control, name: "assetIds" });
  const linkedAssetOptions = useMemo(
    () => (runbook?.assets ?? []).map((asset) => assetOption(asset)),
    [runbook?.assets]
  );
  const assetPicker = useAssetPicker({
    selectedIds: assetIds,
    known: linkedAssetOptions,
    status: AssetStatus.ACTIVE,
    enabled: open,
  });
  const assetsQuery = assetPicker.query;

  // The dialog stays mounted between uses, so each opening starts from the
  // runbook it was opened for.
  useEffect(() => {
    if (open) form.reset(runbookFormDefaults(runbook));
  }, [open, runbook, form]);

  /** Names the controls and assets the server refused under their pickers, after the error toast. */
  const markRefusedLinks = (error: Error) => {
    const refused = refusedRunbookLinks(error);
    if (refused.controlIds.length > 0) {
      form.setError("controlIds", {
        message: t("errors.controlsRefused", {
          keys: labelsOf(refused.controlIds, controlOptions),
        }),
      });
    }
    if (refused.assetIds.length > 0) {
      form.setError("assetIds", {
        message: t("errors.assetsRefused", {
          keys: labelsOf(refused.assetIds, assetPicker.options),
        }),
      });
    }
  };

  // A failed request is surfaced by the mutation's error toast; the dialog
  // then stays open with the entered values.
  const onSubmit = (values: RunbookFormValues) => {
    const data = runbookFormToRequest(values);
    const onSuccess = (response: { data?: Runbook }) => {
      onOpenChange(false);
      if (response.data) onSaved?.(response.data);
    };
    if (runbook) {
      updateRunbook.mutate(
        { runbookId: runbook.id, data: { ...data, version: runbook.version } },
        { onSuccess, onError: markRefusedLinks }
      );
      return;
    }
    createRunbook.mutate(data, { onSuccess, onError: markRefusedLinks });
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  const canAddStep = fields.length < RUNBOOK_STEPS_MAX;
  const canRemoveStep = fields.length > RUNBOOK_STEPS_MIN;

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[760px]">
        <DialogHeader>
          <DialogTitle>{runbook ? t("editTitle", { key: runbook.key }) : t("add")}</DialogTitle>
          <DialogDescription>
            {runbook ? t("editDescription") : t("addDescription")}
          </DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <TextField
              name="title"
              label={t("fields.title")}
              control={form.control}
              required
              autoComplete="off"
              maxLength={RUNBOOK_TITLE_MAX_LENGTH}
              disabled={isPending}
            />

            <TextareaField
              name="description"
              label={t("fields.description")}
              description={t("fields.descriptionHint")}
              control={form.control}
              rows={4}
              maxLength={RUNBOOK_DESCRIPTION_MAX_LENGTH}
              disabled={isPending}
            />

            <div className="flex flex-col gap-1">
              <SelectField
                isMulti
                name="controlIds"
                label={t("fields.controls")}
                description={t("fields.controlsHint")}
                control={form.control}
                options={controlOptions}
                placeholder={t("fields.controlsPlaceholder")}
                searchPlaceholder={tCommon("search")}
                isLoading={controlsQuery.isPending}
                contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
                disabled={isPending}
              />
              {controlsQuery.isError && (
                <PickerLoadError
                  isRetrying={controlsQuery.isFetching}
                  onRetry={() => void controlsQuery.refetch()}
                />
              )}
            </div>

            <div className="flex flex-col gap-1">
              <SelectField
                isMulti
                name="assetIds"
                label={t("fields.assets")}
                description={t("fields.assetsHint")}
                control={form.control}
                options={assetPicker.options}
                placeholder={t("fields.assetsPlaceholder")}
                searchPlaceholder={tCommon("search")}
                isLoading={assetPicker.isLoading}
                onSearchChange={assetPicker.onSearchChange}
                contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
                disabled={isPending}
              />
              {assetsQuery.isError && (
                <PickerLoadError
                  isRetrying={assetsQuery.isFetching}
                  onRetry={() => void assetsQuery.refetch()}
                />
              )}
            </div>

            <section className="flex flex-col gap-3" aria-label={t("fields.steps")}>
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-sm font-semibold">
                  {t("fields.steps")}{" "}
                  <span className="text-muted-foreground font-mono text-xs tabular-nums">
                    {t("stepLimit", { count: fields.length, max: RUNBOOK_STEPS_MAX })}
                  </span>
                </h3>
              </div>

              <ol className="flex flex-col gap-3">
                {fields.map((field, index) => (
                  <li
                    key={field.fieldKey}
                    className={cn(CARD_SURFACE_CLASS, "flex flex-col gap-3 p-3")}
                  >
                    <div className="flex items-center gap-2">
                      <span className="text-muted-foreground text-xs font-medium">
                        {t("stepNumber", { number: index + 1 })}
                      </span>
                      <div className="ml-auto flex items-center gap-1">
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon-sm"
                          aria-label={t("moveStepUp", { number: index + 1 })}
                          title={t("moveStepUp", { number: index + 1 })}
                          disabled={isPending || index === 0}
                          onClick={() => swap(index, index - 1)}
                        >
                          <ArrowUp className="h-4 w-4" />
                        </Button>
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon-sm"
                          aria-label={t("moveStepDown", { number: index + 1 })}
                          title={t("moveStepDown", { number: index + 1 })}
                          disabled={isPending || index === fields.length - 1}
                          onClick={() => swap(index, index + 1)}
                        >
                          <ArrowDown className="h-4 w-4" />
                        </Button>
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon-sm"
                          aria-label={t("removeStep", { number: index + 1 })}
                          title={t("removeStep", { number: index + 1 })}
                          className="text-destructive hover:text-destructive hover:[&_svg]:text-destructive"
                          disabled={isPending || !canRemoveStep}
                          onClick={() => remove(index)}
                        >
                          <Trash2 className="h-4 w-4" />
                        </Button>
                      </div>
                    </div>

                    <TextField
                      name={`steps.${index}.title`}
                      label={t("fields.stepTitle")}
                      control={form.control}
                      required
                      autoComplete="off"
                      maxLength={RUNBOOK_STEP_TITLE_MAX_LENGTH}
                      disabled={isPending}
                    />
                    <TextareaField
                      name={`steps.${index}.instructions`}
                      label={t("fields.instructions")}
                      control={form.control}
                      required
                      rows={3}
                      maxLength={RUNBOOK_STEP_INSTRUCTIONS_MAX_LENGTH}
                      disabled={isPending}
                    />
                    <TextareaField
                      name={`steps.${index}.command`}
                      label={t("fields.command")}
                      description={t("fields.commandHint")}
                      control={form.control}
                      rows={2}
                      className="font-mono text-xs"
                      maxLength={RUNBOOK_STEP_COMMAND_MAX_LENGTH}
                      disabled={isPending}
                    />
                    <TextareaField
                      name={`steps.${index}.expectedOutcome`}
                      label={t("fields.expectedOutcome")}
                      control={form.control}
                      required
                      rows={2}
                      maxLength={RUNBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH}
                      disabled={isPending}
                    />
                  </li>
                ))}
              </ol>

              <Button
                type="button"
                variant="outline"
                size="sm"
                className="self-start"
                disabled={isPending || !canAddStep}
                onClick={() => append(emptyRunbookStep())}
              >
                <Plus className="h-4 w-4" />
                {canAddStep ? t("addStep") : t("stepsFull", { max: RUNBOOK_STEPS_MAX })}
              </Button>
            </section>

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
