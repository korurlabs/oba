"use client";

import { useEffect, useMemo, useState } from "react";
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
import {
  SelectField,
  SelectFieldStandalone,
  TextField,
  TextareaField,
  type SelectOption,
} from "@oba/shared/features/form";
import { AttachmentSection, StorageEntityType } from "@oba/shared/features/attachments";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { useAllTickets } from "@/features/all-tickets/hooks/use-all-tickets";
import { useBackupRuns } from "@/features/backups/hooks/use-backups";
import { useControls } from "../hooks/use-controls";
import { useSaveEvidence } from "../hooks/use-evidence";
import { evidenceFormDefaults, evidenceFormToRequest } from "../lib/register-forms";
import {
  EVIDENCE_DESCRIPTION_MAX_LENGTH,
  EVIDENCE_TITLE_MAX_LENGTH,
  EVIDENCE_TYPES,
  EvidenceType,
  createEvidenceFormSchema,
  type Evidence,
  type EvidenceFormInput,
  type EvidenceFormValues,
} from "../schemas";

/** Tickets offered at once by the ticket picker; the search narrows them on the server. */
const TICKET_PICKER_AMOUNT = 20;
/** Latest backup runs offered by the backup run picker. */
const BACKUP_RUN_PICKER_AMOUNT = 50;

interface EvidenceDialogProps {
  /** The evidence to edit; absent when one is added. */
  evidence?: Evidence;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/** The ticket picker: the reader's tickets matching the typed key or title. */
function TicketSourceField({ evidence, disabled }: { evidence?: Evidence; disabled: boolean }) {
  const t = useTranslations("compliance.evidence");
  const [search, setSearch] = useState("");
  const params = useMemo(
    () => ({ search: search.trim() || undefined, amount: TICKET_PICKER_AMOUNT }),
    [search]
  );
  const query = useAllTickets(params);
  const options = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    if (evidence?.ticket) {
      byId.set(evidence.ticket.id, {
        value: evidence.ticket.id,
        label: `${evidence.ticket.key} · ${evidence.ticket.title}`,
      });
    }
    for (const ticket of query.data?.data ?? []) {
      byId.set(ticket.id, { value: ticket.id, label: `${ticket.key} · ${ticket.title}` });
    }
    return [...byId.values()];
  }, [evidence?.ticket, query.data?.data]);

  return (
    <FormField<EvidenceFormInput, "ticketId">
      name="ticketId"
      render={({ field }) => (
        <FormItem>
          <div className="flex items-center gap-1 leading-5">
            <FormLabel>{t("fields.ticket")}</FormLabel>
            <span className="text-destructive text-sm">*</span>
          </div>
          <FormControl>
            <SelectFieldStandalone
              value={field.value}
              onValueChange={field.onChange}
              options={options}
              placeholder={t("fields.ticketPlaceholder")}
              isLoading={query.isFetching}
              onSearchChange={setSearch}
              clearable
              disabled={disabled}
            />
          </FormControl>
          <FormMessage />
        </FormItem>
      )}
    />
  );
}

/** The backup run picker: the latest runs of the organization's backup sources. */
function BackupRunSourceField({ disabled }: { disabled: boolean }) {
  const t = useTranslations("compliance.evidence");
  const { formatDate } = useDateFormat();
  const query = useBackupRuns({
    page: 1,
    amount: BACKUP_RUN_PICKER_AMOUNT,
    sortBy: "completedAt",
    sortDirection: "desc",
  });
  const options = useMemo(
    (): SelectOption[] =>
      (query.data?.data ?? []).map((run) => ({
        value: run.id,
        label: `${run.externalName} · ${formatDate(run.completedAt)}`,
      })),
    [query.data?.data, formatDate]
  );
  return (
    <FormField<EvidenceFormInput, "backupRunId">
      name="backupRunId"
      render={({ field }) => (
        <FormItem>
          <div className="flex items-center gap-1 leading-5">
            <FormLabel>{t("fields.backupRun")}</FormLabel>
            <span className="text-destructive text-sm">*</span>
          </div>
          <FormControl>
            <SelectFieldStandalone
              value={field.value}
              onValueChange={field.onChange}
              options={options}
              placeholder={t("fields.backupRunPlaceholder")}
              isLoading={query.isPending}
              clearable
              disabled={disabled}
            />
          </FormControl>
          <FormMessage />
        </FormItem>
      )}
    />
  );
}

/**
 * Adds or edits an evidence item: what it proves, where the proof comes from
 * and which controls it supports. The source field follows the type: a
 * Kazan pull request link, a ticket, a backup run, or files. Files picked
 * for a new item are uploaded right after it is created; on an existing one
 * they are uploaded at once.
 */
export function EvidenceDialog({ evidence, open, onOpenChange }: EvidenceDialogProps) {
  const t = useTranslations("compliance");
  const tEvidence = useTranslations("compliance.evidence");
  const tCommon = useTranslations("common");
  const schema = useMemo(
    () => createEvidenceFormSchema(t, { requireStagedFiles: !evidence }),
    [t, evidence]
  );
  const saveEvidence = useSaveEvidence();
  const isPending = saveEvidence.isPending;
  const [stagedFiles, setStagedFiles] = useState<File[]>([]);
  const [attachmentResetKey, setAttachmentResetKey] = useState(0);

  const controlsQuery = useControls();
  const controlOptions = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    for (const control of evidence?.controls ?? []) {
      byId.set(control.id, { value: control.id, label: `${control.key} · ${control.name}` });
    }
    for (const control of controlsQuery.data?.data ?? []) {
      byId.set(control.id, { value: control.id, label: `${control.key} · ${control.name}` });
    }
    return [...byId.values()];
  }, [evidence?.controls, controlsQuery.data?.data]);
  const typeOptions = useMemo(
    (): SelectOption[] =>
      EVIDENCE_TYPES.map((value) => ({ value, label: tEvidence(`types.${value}`) })),
    [tEvidence]
  );

  const form = useForm<EvidenceFormInput, unknown, EvidenceFormValues>({
    resolver: zodResolver(schema),
    defaultValues: evidenceFormDefaults(evidence),
    mode: "onChange",
  });
  const type = useWatch({ control: form.control, name: "type" });

  // The dialog stays mounted between uses, so each opening starts from the
  // evidence it was opened for, with no files staged.
  useEffect(() => {
    if (!open) return;
    form.reset(evidenceFormDefaults(evidence));
    setStagedFiles([]);
    setAttachmentResetKey((current) => current + 1);
  }, [open, evidence, form]);

  const handleStagedFilesChange = (files: File[]) => {
    setStagedFiles(files);
    form.setValue("stagedFileCount", files.length, { shouldValidate: true });
  };

  const onSubmit = (values: EvidenceFormValues) => {
    saveEvidence.mutate(
      {
        evidenceId: evidence?.id,
        data: evidenceFormToRequest(values),
        stagedFiles: values.type === EvidenceType.FILE ? stagedFiles : [],
      },
      { onSuccess: () => onOpenChange(false) }
    );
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
          <DialogTitle>
            {evidence ? tEvidence("editTitle", { key: evidence.key }) : tEvidence("add")}
          </DialogTitle>
          <DialogDescription>{tEvidence("dialogDescription")}</DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <TextField
              name="title"
              label={tEvidence("fields.title")}
              control={form.control}
              required
              autoComplete="off"
              maxLength={EVIDENCE_TITLE_MAX_LENGTH}
              disabled={isPending}
            />

            <TextareaField
              name="description"
              label={tEvidence("fields.description")}
              description={tEvidence("fields.descriptionHint")}
              control={form.control}
              rows={3}
              maxLength={EVIDENCE_DESCRIPTION_MAX_LENGTH}
              disabled={isPending}
            />

            <SelectField
              name="type"
              label={tEvidence("fields.type")}
              control={form.control}
              required
              options={typeOptions}
              disabled={isPending}
            />

            {type === EvidenceType.PULL_REQUEST && (
              <TextField
                name="pullRequest"
                label={tEvidence("fields.pullRequest")}
                description={tEvidence("fields.pullRequestHint")}
                control={form.control}
                required
                autoComplete="off"
                disabled={isPending}
              />
            )}
            {type === EvidenceType.TICKET && (
              <TicketSourceField evidence={evidence} disabled={isPending} />
            )}
            {type === EvidenceType.BACKUP_RUN && <BackupRunSourceField disabled={isPending} />}
            {type === EvidenceType.FILE && (
              <div className="flex flex-col gap-1">
                <AttachmentSection
                  key={attachmentResetKey}
                  entityType={StorageEntityType.EVIDENCE}
                  entityId={evidence?.id}
                  title={tEvidence("fields.files")}
                  onStagedFilesChange={handleStagedFilesChange}
                  readOnly={isPending}
                />
                <FormField<EvidenceFormInput, "stagedFileCount">
                  name="stagedFileCount"
                  render={() => (
                    <FormItem>
                      <FormMessage />
                    </FormItem>
                  )}
                />
              </div>
            )}

            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                name="collectedAt"
                type="date"
                label={tEvidence("fields.collectedAt")}
                control={form.control}
                required
                disabled={isPending}
              />
              <TextField
                name="validUntil"
                type="date"
                label={tEvidence("fields.validUntil")}
                description={tEvidence("fields.validUntilHint")}
                control={form.control}
                disabled={isPending}
              />
            </div>

            <FormField
              control={form.control}
              name="controlIds"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>{tEvidence("fields.controls")}</FormLabel>
                  <FormControl>
                    <SelectFieldStandalone
                      isMulti
                      value={field.value}
                      onValueChange={field.onChange}
                      options={controlOptions}
                      placeholder={tEvidence("fields.controlsPlaceholder")}
                      isLoading={controlsQuery.isPending}
                      disabled={isPending}
                    />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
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
