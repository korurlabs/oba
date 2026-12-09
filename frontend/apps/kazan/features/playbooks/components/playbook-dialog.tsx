"use client";

import { useEffect, useMemo } from "react";
import { FormProvider, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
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
import { playbookFormDefaults, playbookFormToRequest } from "../lib/playbook-form";
import {
  PLAYBOOK_DESCRIPTION_MAX_LENGTH,
  PLAYBOOK_TITLE_MAX_LENGTH,
  createPlaybookFormSchema,
  type Playbook,
  type PlaybookFormInput,
  type PlaybookFormValues,
} from "../schemas";

/** Every runbook, by key: the picker searches them in the browser. */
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
 * Writes or edits a playbook: its title, its scenario with any guidance for
 * the agent, and the 1 to 20 runbooks the agent may choose from. The agent
 * decides which of them apply and in what order, so the dialog keeps no order
 * and no condition per runbook. An edit sends the version it was opened on;
 * if someone else saved the playbook meanwhile, the server refuses it and the
 * error toast says so. Runbooks the server refuses (deleted meanwhile, or
 * listed twice) are named by key under the runbook select.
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

  // The dialog stays mounted between uses, so each opening starts from the
  // playbook it was opened for.
  useEffect(() => {
    if (open) form.reset(playbookFormDefaults(playbook));
  }, [open, playbook, form]);

  // The stored runbooks stay listed even before the runbook list loads, so a
  // selected runbook never shows blank.
  const runbooksById = useMemo((): Map<string, { key: string; title: string }> => {
    const byId = new Map<string, { key: string; title: string }>();
    for (const runbook of playbook?.runbooks ?? []) {
      byId.set(runbook.runbookId, { key: runbook.runbookKey, title: runbook.runbookTitle });
    }
    for (const runbook of runbooksQuery.data?.data ?? []) {
      byId.set(runbook.id, { key: runbook.key, title: runbook.title });
    }
    return byId;
  }, [playbook, runbooksQuery.data]);

  const runbookOptions = useMemo(
    (): SelectOption[] =>
      [...runbooksById.entries()].map(([id, runbook]) => ({
        value: id,
        label: `${runbook.key} · ${runbook.title}`,
      })),
    [runbooksById]
  );

  /** Names the runbooks the server refused under the select, after the error toast. */
  const markRefusedRunbooks = (error: Error) => {
    const refused = refusedRunbookIds(error);
    if (refused.length === 0) return;
    const keys = refused.map((id) => runbooksById.get(id)?.key ?? id).join(", ");
    form.setError("runbookIds", { message: t("errors.runbookRefused", { keys }) });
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

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[640px]">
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

            <div className="flex flex-col gap-1">
              <SelectField
                isMulti
                name="runbookIds"
                label={t("fields.runbooks")}
                description={t("fields.runbooksHint")}
                control={form.control}
                required
                options={runbookOptions}
                placeholder={t("fields.runbooksPlaceholder")}
                searchPlaceholder={tCommon("search")}
                isLoading={runbooksQuery.isPending}
                contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
                disabled={isPending}
              />
              {runbooksQuery.isError && (
                <p role="alert" className="text-destructive text-xs">
                  {t("runbooksLoadError")}
                </p>
              )}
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
