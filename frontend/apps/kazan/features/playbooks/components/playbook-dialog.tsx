"use client";

import { useEffect, useMemo } from "react";
import { FormProvider, useFieldArray, useForm } from "react-hook-form";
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
import { useRunbooks } from "@/features/runbooks/hooks/use-runbooks";
import { RunbookSortBy, type RunbookListParams } from "@/features/runbooks/schemas";
import { useCreatePlaybook, useUpdatePlaybook } from "../hooks/use-playbooks";
import { refusedRunbookIds } from "../lib/playbook-errors";
import { emptyPlaybookEntry, playbookFormDefaults, playbookFormToRequest } from "../lib/playbook-form";
import {
  PLAYBOOK_CONDITION_MAX_LENGTH,
  PLAYBOOK_DESCRIPTION_MAX_LENGTH,
  PLAYBOOK_RUNBOOKS_MAX,
  PLAYBOOK_RUNBOOKS_MIN,
  PLAYBOOK_TITLE_MAX_LENGTH,
  createPlaybookFormSchema,
  type Playbook,
  type PlaybookFormInput,
  type PlaybookFormValues,
} from "../schemas";

/** Every runbook, by key: the entry picker searches them in the browser. */
const RUNBOOK_PICKER_PARAMS: RunbookListParams = {
  sortBy: RunbookSortBy.key,
  sortDirection: "asc",
};

interface PlaybookDialogProps {
  /** The playbook to edit; absent when one is written. */
  playbook?: Playbook;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Called with the stored playbook once the server has saved it. */
  onSaved?: (playbook: Playbook) => void;
}

/**
 * Writes or edits a playbook: its title, its scenario and 1 to 20 entries in
 * the order the agent considers them, each a runbook and the condition under
 * which to run it. A runbook appears once per playbook. An edit sends the
 * version it was opened on; if someone else saved the playbook meanwhile,
 * the server refuses it and the error toast says so. A runbook the server
 * refuses (deleted meanwhile, or listed twice) is marked on its row.
 */
export function PlaybookDialog({ playbook, open, onOpenChange, onSaved }: PlaybookDialogProps) {
  const t = useTranslations("playbooks");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createPlaybookFormSchema(t), [t]);
  const createPlaybook = useCreatePlaybook();
  const updatePlaybook = useUpdatePlaybook();
  const isPending = createPlaybook.isPending || updatePlaybook.isPending;
  const runbooksQuery = useRunbooks(RUNBOOK_PICKER_PARAMS);

  const form = useForm<PlaybookFormInput, unknown, PlaybookFormValues>({
    resolver: zodResolver(schema),
    defaultValues: playbookFormDefaults(playbook),
    mode: "onChange",
  });
  const { fields, append, remove, swap } = useFieldArray({
    control: form.control,
    name: "runbooks",
    keyName: "fieldKey",
  });

  // The dialog stays mounted between uses, so each opening starts from the
  // playbook it was opened for.
  useEffect(() => {
    if (open) form.reset(playbookFormDefaults(playbook));
  }, [open, playbook, form]);

  // The stored entries stay listed even before the runbook list loads, so a
  // row never shows a blank runbook.
  const runbookOptions = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    for (const entry of playbook?.runbooks ?? []) {
      byId.set(entry.runbookId, {
        value: entry.runbookId,
        label: `${entry.runbookKey} · ${entry.runbookTitle}`,
      });
    }
    for (const runbook of runbooksQuery.data?.data ?? []) {
      byId.set(runbook.id, { value: runbook.id, label: `${runbook.key} · ${runbook.title}` });
    }
    return [...byId.values()];
  }, [playbook, runbooksQuery.data]);

  /** Marks each row whose runbook the server refused, after the error toast. */
  const markRefusedRunbooks = (error: Error) => {
    const refused = new Set(refusedRunbookIds(error));
    if (refused.size === 0) return;
    form.getValues("runbooks").forEach((entry, index) => {
      if (refused.has(entry.runbookId)) {
        form.setError(`runbooks.${index}.runbookId`, { message: t("errors.runbookRefused") });
      }
    });
  };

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
        { onSuccess, onError: markRefusedRunbooks }
      );
      return;
    }
    createPlaybook.mutate(data, { onSuccess, onError: markRefusedRunbooks });
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  const canAddEntry = fields.length < PLAYBOOK_RUNBOOKS_MAX;
  const canRemoveEntry = fields.length > PLAYBOOK_RUNBOOKS_MIN;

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

            <section className="flex flex-col gap-3" aria-label={t("fields.runbooks")}>
              <h3 className="kazan-grid-heading">
                {t("fields.runbooks")}{" "}
                <span className="text-muted-foreground font-mono text-xs tabular-nums">
                  {t("entryLimit", { count: fields.length, max: PLAYBOOK_RUNBOOKS_MAX })}
                </span>
              </h3>
              {runbooksQuery.isError && (
                <p role="alert" className="text-destructive text-xs">
                  {t("runbooksLoadError")}
                </p>
              )}

              <ol className="flex flex-col gap-3">
                {fields.map((field, index) => (
                  <li
                    key={field.fieldKey}
                    className="kazan-grid-frame bg-card flex flex-col gap-3 p-3"
                  >
                    <div className="flex items-center gap-2">
                      <span className="kazan-grid-label">
                        {t("entryNumber", { number: index + 1 })}
                      </span>
                      <div className="ml-auto flex items-center gap-1">
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon-sm"
                          aria-label={t("moveEntryUp", { number: index + 1 })}
                          title={t("moveEntryUp", { number: index + 1 })}
                          disabled={isPending || index === 0}
                          onClick={() => swap(index, index - 1)}
                        >
                          <ArrowUp className="h-4 w-4" />
                        </Button>
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon-sm"
                          aria-label={t("moveEntryDown", { number: index + 1 })}
                          title={t("moveEntryDown", { number: index + 1 })}
                          disabled={isPending || index === fields.length - 1}
                          onClick={() => swap(index, index + 1)}
                        >
                          <ArrowDown className="h-4 w-4" />
                        </Button>
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon-sm"
                          aria-label={t("removeEntry", { number: index + 1 })}
                          title={t("removeEntry", { number: index + 1 })}
                          className="text-destructive hover:text-destructive hover:[&_svg]:text-destructive"
                          disabled={isPending || !canRemoveEntry}
                          onClick={() => remove(index)}
                        >
                          <Trash2 className="h-4 w-4" />
                        </Button>
                      </div>
                    </div>

                    <SelectField
                      name={`runbooks.${index}.runbookId`}
                      label={t("fields.runbook")}
                      control={form.control}
                      options={runbookOptions}
                      placeholder={t("fields.runbookPlaceholder")}
                      searchPlaceholder={tCommon("search")}
                      isLoading={runbooksQuery.isPending}
                      contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
                      required
                      disabled={isPending}
                    />
                    <TextareaField
                      name={`runbooks.${index}.condition`}
                      label={t("fields.condition")}
                      description={t("fields.conditionHint")}
                      placeholder={t("fields.conditionPlaceholder")}
                      control={form.control}
                      required
                      rows={2}
                      maxLength={PLAYBOOK_CONDITION_MAX_LENGTH}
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
                disabled={isPending || !canAddEntry}
                onClick={() => append(emptyPlaybookEntry())}
              >
                <Plus className="h-4 w-4" />
                {canAddEntry ? t("addEntry") : t("entriesFull", { max: PLAYBOOK_RUNBOOKS_MAX })}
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
