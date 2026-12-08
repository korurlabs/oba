"use client";

import { useEffect, useMemo } from "react";
import { FormProvider, useFieldArray, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { ArrowDown, ArrowUp, Plus, Trash2 } from "lucide-react";
import { TextField, TextareaField } from "@oba/shared/features/form";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { useCreatePlaybook, useUpdatePlaybook } from "../hooks/use-playbooks";
import {
  emptyPlaybookStep,
  playbookFormDefaults,
  playbookFormToRequest,
} from "../lib/playbook-form";
import {
  PLAYBOOK_DESCRIPTION_MAX_LENGTH,
  PLAYBOOK_STEPS_MAX,
  PLAYBOOK_STEPS_MIN,
  PLAYBOOK_STEP_COMMAND_MAX_LENGTH,
  PLAYBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH,
  PLAYBOOK_STEP_INSTRUCTIONS_MAX_LENGTH,
  PLAYBOOK_STEP_TITLE_MAX_LENGTH,
  PLAYBOOK_TITLE_MAX_LENGTH,
  createPlaybookFormSchema,
  type Playbook,
  type PlaybookFormInput,
  type PlaybookFormValues,
} from "../schemas";

interface PlaybookDialogProps {
  /** The playbook to edit; absent when one is written. */
  playbook?: Playbook;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Called with the stored playbook once the server has saved it. */
  onSaved?: (playbook: Playbook) => void;
}

/**
 * Writes or edits a playbook: its title, its description and its steps in the
 * order they are worked. A playbook holds 1 to 50 steps, so the last step
 * cannot be removed and no step can be added past the fiftieth. The key is
 * given by the server on create and never changes, so the edit title names it.
 * An edit sends the version it was opened on; if someone else saved the
 * playbook meanwhile, the server refuses it and the error toast says so.
 */
export function PlaybookDialog({ playbook, open, onOpenChange, onSaved }: PlaybookDialogProps) {
  const t = useTranslations("playbooks");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createPlaybookFormSchema(t), [t]);
  const createPlaybook = useCreatePlaybook();
  const updatePlaybook = useUpdatePlaybook();
  const isPending = createPlaybook.isPending || updatePlaybook.isPending;

  const form = useForm<PlaybookFormInput, unknown, PlaybookFormValues>({
    resolver: zodResolver(schema),
    defaultValues: playbookFormDefaults(playbook),
    mode: "onChange",
  });
  const { fields, append, remove, swap } = useFieldArray({
    control: form.control,
    name: "steps",
    keyName: "fieldKey",
  });

  // The dialog stays mounted between uses, so each opening starts from the
  // playbook it was opened for.
  useEffect(() => {
    if (open) form.reset(playbookFormDefaults(playbook));
  }, [open, playbook, form]);

  // A failed request is surfaced by the mutation's error toast; the dialog
  // then stays open with the entered values.
  const onSubmit = (values: PlaybookFormValues) => {
    const data = playbookFormToRequest(values);
    const onSuccess = (response: { data?: Playbook }) => {
      onOpenChange(false);
      if (response.data) onSaved?.(response.data);
    };
    if (playbook) {
      updatePlaybook.mutate(
        { playbookId: playbook.id, data: { ...data, version: playbook.version } },
        { onSuccess }
      );
      return;
    }
    createPlaybook.mutate(data, { onSuccess });
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  const canAddStep = fields.length < PLAYBOOK_STEPS_MAX;
  const canRemoveStep = fields.length > PLAYBOOK_STEPS_MIN;

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[760px]">
        <DialogHeader>
          <DialogTitle>{playbook ? t("editTitle", { key: playbook.key }) : t("add")}</DialogTitle>
          <DialogDescription>
            {playbook ? t("editDescription") : t("addDescription")}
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
              maxLength={PLAYBOOK_TITLE_MAX_LENGTH}
              disabled={isPending}
            />

            <TextareaField
              name="description"
              label={t("fields.description")}
              description={t("fields.descriptionHint")}
              control={form.control}
              rows={4}
              maxLength={PLAYBOOK_DESCRIPTION_MAX_LENGTH}
              disabled={isPending}
            />

            <section className="flex flex-col gap-3" aria-label={t("fields.steps")}>
              <div className="flex items-center justify-between gap-2">
                <h3 className="kazan-grid-heading">
                  {t("fields.steps")}{" "}
                  <span className="text-muted-foreground font-mono text-xs tabular-nums">
                    {t("stepLimit", { count: fields.length, max: PLAYBOOK_STEPS_MAX })}
                  </span>
                </h3>
              </div>

              <ol className="flex flex-col gap-3">
                {fields.map((field, index) => (
                  <li
                    key={field.fieldKey}
                    className="kazan-grid-frame bg-card flex flex-col gap-3 p-3"
                  >
                    <div className="flex items-center gap-2">
                      <span className="kazan-grid-label">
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
                      maxLength={PLAYBOOK_STEP_TITLE_MAX_LENGTH}
                      disabled={isPending}
                    />
                    <TextareaField
                      name={`steps.${index}.instructions`}
                      label={t("fields.instructions")}
                      control={form.control}
                      required
                      rows={3}
                      maxLength={PLAYBOOK_STEP_INSTRUCTIONS_MAX_LENGTH}
                      disabled={isPending}
                    />
                    <TextareaField
                      name={`steps.${index}.command`}
                      label={t("fields.command")}
                      description={t("fields.commandHint")}
                      control={form.control}
                      rows={2}
                      className="font-mono text-xs"
                      maxLength={PLAYBOOK_STEP_COMMAND_MAX_LENGTH}
                      disabled={isPending}
                    />
                    <TextareaField
                      name={`steps.${index}.expectedOutcome`}
                      label={t("fields.expectedOutcome")}
                      control={form.control}
                      required
                      rows={2}
                      maxLength={PLAYBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH}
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
                onClick={() => append(emptyPlaybookStep())}
              >
                <Plus className="h-4 w-4" />
                {canAddStep ? t("addStep") : t("stepsFull", { max: PLAYBOOK_STEPS_MAX })}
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
