"use client";

import { useEffect, useMemo, useState } from "react";
import { FormProvider, useForm, useWatch, type Control } from "react-hook-form";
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
import {
  SelectField,
  TextField,
  TextareaField,
  type SelectOption,
} from "@oba/shared/features/form";
import { AttachmentSection, StorageEntityType } from "@oba/shared/features/attachments";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { useAllTickets } from "@/features/all-tickets/hooks/use-all-tickets";
import { useBackupRuns } from "@/features/backups/hooks/use-backups";
import { useControls } from "../hooks/use-controls";
import { useCreateEvidence, useUpdateEvidence, type CreatedEvidence } from "../hooks/use-evidence";
import { evidenceFormDefaults, evidenceFormToRequest } from "../lib/register-forms";
import {
  EVIDENCE_DESCRIPTION_MAX_LENGTH,
  EVIDENCE_TITLE_MAX_LENGTH,
  EVIDENCE_TYPES,
  EvidenceType,
  SortDirection,
  createEvidenceFormSchema,
  type Evidence,
  type EvidenceFormInput,
  type EvidenceFormValues,
} from "../schemas";
import { PickerLoadError } from "./picker-load-error";

/** Tickets offered at once by the ticket picker; the search narrows them on the server. */
const TICKET_PICKER_AMOUNT = 20;
/** Latest backup runs offered by the backup run picker. */
const BACKUP_RUN_PICKER_AMOUNT = 50;

type EvidenceFormControl = Control<EvidenceFormInput, unknown, EvidenceFormValues>;

interface EvidenceDialogProps {
  /** The evidence to edit; absent when one is added. */
  evidence?: Evidence;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

interface SourceFieldProps {
  control: EvidenceFormControl;
  evidence?: Evidence;
  disabled: boolean;
}

/** The ticket picker: the reader's tickets matching the typed key or title. */
function TicketSourceField({ control, evidence, disabled }: SourceFieldProps) {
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
    <div className="flex flex-col gap-1">
      <SelectField
        name="ticketId"
        label={t("fields.ticket")}
        control={control}
        required
        options={options}
        placeholder={t("fields.ticketPlaceholder")}
        isLoading={query.isFetching}
        onSearchChange={setSearch}
        clearable
        disabled={disabled}
      />
      {query.isError && (
        <PickerLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      )}
    </div>
  );
}

/** The backup run picker: the latest runs of the organization's backup sources. */
function BackupRunSourceField({ control, disabled }: SourceFieldProps) {
  const t = useTranslations("compliance.evidence");
  const { formatDateTime } = useDateFormat();
  const query = useBackupRuns({
    page: 1,
    amount: BACKUP_RUN_PICKER_AMOUNT,
    sortBy: "completedAt",
    sortDirection: SortDirection.desc,
  });
  const options = useMemo(
    (): SelectOption[] =>
      (query.data?.data ?? []).map((run) => ({
        value: run.id,
        label: `${run.externalName} · ${formatDateTime(run.completedAt)}`,
      })),
    [query.data?.data, formatDateTime]
  );
  return (
    <div className="flex flex-col gap-1">
      <SelectField
        name="backupRunId"
        label={t("fields.backupRun")}
        control={control}
        required
        options={options}
        placeholder={t("fields.backupRunPlaceholder")}
        isLoading={query.isPending}
        clearable
        disabled={disabled}
      />
      {query.isError && (
        <PickerLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      )}
    </div>
  );
}

interface EvidenceFormProps {
  evidence?: Evidence;
  createEvidence: ReturnType<typeof useCreateEvidence>;
  updateEvidence: ReturnType<typeof useUpdateEvidence>;
  onClose: () => void;
}

/**
 * The form inside the open dialog. It mounts with the dialog's content, so
 * its picker queries run only while the dialog is open and each opening
 * starts from the evidence it was opened for, with no files staged. When a
 * new file evidence is created but its upload fails, the form switches to
 * editing that evidence, where files upload straight to it, so a retry
 * never creates a second one.
 */
function EvidenceForm({ evidence, createEvidence, updateEvidence, onClose }: EvidenceFormProps) {
  const t = useTranslations("compliance");
  const tEvidence = useTranslations("compliance.evidence");
  const tCommon = useTranslations("common");
  const [created, setCreated] = useState<Evidence | undefined>(undefined);
  const target = evidence ?? created;
  const schema = useMemo(
    () => createEvidenceFormSchema(t, { requireStagedFiles: !target }),
    [t, target]
  );
  const isPending = createEvidence.isPending || updateEvidence.isPending;
  const [stagedFiles, setStagedFiles] = useState<File[]>([]);

  const controlsQuery = useControls();
  const controlOptions = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    for (const control of target?.controls ?? []) {
      byId.set(control.id, { value: control.id, label: `${control.key} · ${control.name}` });
    }
    for (const control of controlsQuery.data?.data ?? []) {
      byId.set(control.id, { value: control.id, label: `${control.key} · ${control.name}` });
    }
    return [...byId.values()];
  }, [target?.controls, controlsQuery.data?.data]);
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
  const fileError = form.formState.errors.stagedFileCount?.message;

  // Once the evidence exists its files upload straight to it, so the staged
  // file rule no longer applies; validate again under the new schema.
  useEffect(() => {
    if (created) void form.trigger();
  }, [created, form]);

  const handleStagedFilesChange = (files: File[]) => {
    setStagedFiles(files);
    form.setValue("stagedFileCount", files.length, { shouldValidate: true });
  };

  // A failed request is surfaced by the mutation's toast; the dialog then
  // stays open with the entered values.
  const onSubmit = (values: EvidenceFormValues) => {
    const data = evidenceFormToRequest(values);
    if (target) {
      updateEvidence.mutate({ evidenceId: target.id, data }, { onSuccess: onClose });
      return;
    }
    createEvidence.mutate(
      { data, stagedFiles: values.type === EvidenceType.FILE ? stagedFiles : [] },
      {
        onSuccess: ({ evidence: saved, uploadError }: CreatedEvidence) => {
          if (!uploadError) {
            onClose();
            return;
          }
          setStagedFiles([]);
          setCreated(saved);
        },
      }
    );
  };

  return (
    <>
      <DialogHeader>
        <DialogTitle>
          {target ? tEvidence("editTitle", { key: target.key }) : tEvidence("add")}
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
            <TicketSourceField control={form.control} evidence={target} disabled={isPending} />
          )}
          {type === EvidenceType.BACKUP_RUN && (
            <BackupRunSourceField control={form.control} disabled={isPending} />
          )}
          {type === EvidenceType.FILE && (
            <div className="flex flex-col gap-1">
              <AttachmentSection
                key={target?.id ?? "new"}
                entityType={StorageEntityType.EVIDENCE}
                entityId={target?.id}
                title={tEvidence("fields.files")}
                onStagedFilesChange={handleStagedFilesChange}
                readOnly={isPending}
              />
              {fileError && (
                <p role="alert" className="text-destructive text-sm">
                  {fileError}
                </p>
              )}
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

          <div className="flex flex-col gap-1">
            <SelectField
              isMulti
              name="controlIds"
              label={tEvidence("fields.controls")}
              control={form.control}
              options={controlOptions}
              placeholder={tEvidence("fields.controlsPlaceholder")}
              isLoading={controlsQuery.isPending}
              disabled={isPending}
            />
            {controlsQuery.isError && (
              <PickerLoadError
                isRetrying={controlsQuery.isFetching}
                onRetry={() => void controlsQuery.refetch()}
              />
            )}
          </div>

          <DialogFooter>
            <Button type="button" variant="ghost" onClick={onClose} disabled={isPending}>
              {tCommon("cancel")}
            </Button>
            <Button type="submit" disabled={isPending || !form.formState.isValid}>
              {isPending ? tCommon("saving") : tCommon("save")}
            </Button>
          </DialogFooter>
        </form>
      </FormProvider>
    </>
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
  const createEvidence = useCreateEvidence();
  const updateEvidence = useUpdateEvidence();
  const isPending = createEvidence.isPending || updateEvidence.isPending;

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[640px]">
        <EvidenceForm
          evidence={evidence}
          createEvidence={createEvidence}
          updateEvidence={updateEvidence}
          onClose={() => onOpenChange(false)}
        />
      </DialogContent>
    </Dialog>
  );
}
