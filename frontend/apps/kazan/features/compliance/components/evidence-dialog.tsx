"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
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
} from "@oba/ui/sky/dialog";
import { Button } from "@oba/ui/sky/button";
import {
  SelectField,
  TextField,
  TextareaField,
  type SelectOption,
} from "@oba/shared/features/form";
import { AttachmentSection, StorageEntityType } from "@oba/shared/features/attachments";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { useAllTickets } from "@/features/all-tickets/hooks/use-all-tickets";
import { useTicketByKey } from "@/features/all-tickets/hooks/use-ticket-by-key";
import { useBackupRuns } from "@/features/backups/hooks/use-backups";
import { BackupRunStatus } from "@/features/backups/schemas";
import { TicketType } from "@/types/enums";
import { useControls } from "../hooks/use-controls";
import {
  useCreateEvidence,
  useEvidenceDetail,
  useUpdateEvidence,
  type SavedEvidence,
} from "../hooks/use-evidence";
import { joinSourceParts } from "../lib/evidence-source";
import { evidenceErrorKey } from "../lib/register-errors";
import {
  citesTicket,
  drillTicketControl,
  evidenceFormDefaults,
  evidenceFormToRequest,
  evidenceFormToUpdateRequest,
  withDrillControl,
} from "../lib/register-forms";
import {
  EVIDENCE_DESCRIPTION_MAX_LENGTH,
  EVIDENCE_TITLE_MAX_LENGTH,
  CREATABLE_EVIDENCE_TYPES,
  EvidenceType,
  SortDirection,
  createEvidenceFormSchema,
  type EvidenceControl,
  type EvidenceDetailResponse,
  type EvidenceListResponse,
  type EvidenceFormInput,
  type EvidenceFormValues,
} from "../schemas";
import { PickerLoadError } from "./picker-load-error";
import { RegisterDetailLoader } from "./register-detail-loader";

/** Tickets offered at once by the ticket picker; the search narrows them on the server. */
const TICKET_PICKER_AMOUNT = 20;
/** Latest backup runs offered by the backup run picker. */
const BACKUP_RUN_PICKER_AMOUNT = 50;

type EvidenceFormControl = Control<EvidenceFormInput, unknown, EvidenceFormValues>;

interface EvidenceDialogProps {
  /** The evidence to edit; absent when one is added. */
  evidence?: EvidenceListResponse;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

interface SourceFieldProps {
  control: EvidenceFormControl;
  evidence?: EvidenceDetailResponse;
  disabled: boolean;
}

interface TicketSourceFieldProps extends SourceFieldProps {
  /** True for a drill evidence: only drill tickets are offered. */
  drill: boolean;
  /** Called once per picked drill ticket with the control it exercises, when it has one. */
  onDrillControl: (control: EvidenceControl) => void;
}

/**
 * The ticket picker: the reader's tickets matching the typed key or title.
 * For a drill evidence it offers drill tickets only, the one ticket type the
 * server accepts there, and reports the control the picked drill ticket
 * exercises, which a drill evidence must keep.
 */
function TicketSourceField({
  control,
  evidence,
  disabled,
  drill,
  onDrillControl,
}: TicketSourceFieldProps) {
  const t = useTranslations("compliance.evidence");
  const [search, setSearch] = useState("");
  const params = useMemo(
    () => ({
      search: search.trim() || undefined,
      amount: TICKET_PICKER_AMOUNT,
      types: drill ? [TicketType.DRILL] : undefined,
    }),
    [search, drill]
  );
  const query = useAllTickets(params);
  // The stored ticket is only a choice under the type it was stored with:
  // a change of type clears the field.
  const pickedType = drill ? EvidenceType.DRILL : EvidenceType.TICKET;
  const currentTicketId = evidence?.type === pickedType ? evidence.ticketId : null;
  const currentTicketLabel =
    joinSourceParts([evidence?.ticketKey ?? null, evidence?.ticketTitle ?? null]) ||
    t("source.ticketHidden");
  const options = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    // The linked ticket stays a choice even when the search does not find it.
    if (currentTicketId) {
      byId.set(currentTicketId, { value: currentTicketId, label: currentTicketLabel });
    }
    for (const ticket of query.data?.data ?? []) {
      byId.set(ticket.id, { value: ticket.id, label: `${ticket.key} · ${ticket.title}` });
    }
    return [...byId.values()];
  }, [currentTicketId, currentTicketLabel, query.data?.data]);

  // The stored drill ticket may be missing from the search results, so its
  // control is read by its key; a newly picked one is among the results.
  const ticketId = useWatch({ control, name: "ticketId" });
  const storedTicketQuery = useTicketByKey(evidence?.ticketKey, {
    enabled: drill && currentTicketId !== null && ticketId === currentTicketId,
  });
  const storedTicket = storedTicketQuery.data;
  const pickedControl = useMemo(() => {
    if (!drill) return null;
    const tickets = storedTicket ? [storedTicket, ...(query.data?.data ?? [])] : query.data?.data;
    return drillTicketControl(ticketId, tickets ?? []);
  }, [drill, ticketId, storedTicket, query.data?.data]);
  // Reported once per ticket, so a control the person removes afterwards is
  // not added back while the search results change.
  const reportedTicketId = useRef<string | null>(null);
  useEffect(() => {
    if (!pickedControl || reportedTicketId.current === ticketId) return;
    reportedTicketId.current = ticketId;
    onDrillControl(pickedControl);
  }, [pickedControl, ticketId, onDrillControl]);
  const loadError = query.isError || storedTicketQuery.isError;
  const retry = () => {
    if (query.isError) void query.refetch();
    if (storedTicketQuery.isError) void storedTicketQuery.refetch();
  };

  return (
    <div className="flex flex-col gap-1">
      <SelectField
        name="ticketId"
        label={drill ? t("fields.drillTicket") : t("fields.ticket")}
        control={control}
        required
        options={options}
        placeholder={t("fields.ticketPlaceholder")}
        isLoading={query.isFetching}
        onSearchChange={setSearch}
        clearable
        disabled={disabled}
      />
      {loadError && (
        <PickerLoadError
          isRetrying={query.isFetching || storedTicketQuery.isFetching}
          onRetry={retry}
        />
      )}
    </div>
  );
}

/**
 * The backup run picker: the latest completed runs of the organization's
 * backup sources, the only runs that prove a backup exists. A run in
 * progress or failed is refused by the server as evidence.
 */
function BackupRunSourceField({ control, evidence, disabled }: SourceFieldProps) {
  const t = useTranslations("compliance.evidence");
  const { formatDateTime } = useDateFormat();
  const query = useBackupRuns({
    page: 1,
    amount: BACKUP_RUN_PICKER_AMOUNT,
    sortBy: "startedAt",
    sortDirection: SortDirection.desc,
    status: BackupRunStatus.COMPLETED,
  });
  const currentRunId = evidence?.backupRunId ?? null;
  const currentRunName = evidence?.backupRunName ?? null;
  const currentRunCompletedAt = evidence?.backupRunCompletedAt ?? null;
  const options = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    // The linked run stays a choice even when it is older than the latest runs.
    if (currentRunId) {
      const completedAt = currentRunCompletedAt ? formatDateTime(currentRunCompletedAt) : null;
      byId.set(currentRunId, {
        value: currentRunId,
        label: joinSourceParts([currentRunName, completedAt]) || t("source.backupRun"),
      });
    }
    for (const run of query.data?.data ?? []) {
      byId.set(run.id, {
        value: run.id,
        label: `${run.externalName} · ${formatDateTime(run.finishedAt ?? run.startedAt)}`,
      });
    }
    return [...byId.values()];
  }, [currentRunId, currentRunName, currentRunCompletedAt, query.data?.data, formatDateTime, t]);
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
  evidence?: EvidenceDetailResponse;
  createEvidence: ReturnType<typeof useCreateEvidence>;
  updateEvidence: ReturnType<typeof useUpdateEvidence>;
  onClose: () => void;
}

/**
 * The form inside the open dialog. It mounts with the dialog's content, so
 * its picker queries run only while the dialog is open and each opening
 * starts from the evidence it was opened for, with no files staged. When the
 * evidence is saved but its controls or its staged files fail, the form
 * keeps editing the saved evidence, where files upload straight to it, so a
 * retry never creates a second one.
 */
function EvidenceForm({ evidence, createEvidence, updateEvidence, onClose }: EvidenceFormProps) {
  const t = useTranslations("compliance");
  const tEvidence = useTranslations("compliance.evidence");
  const tCommon = useTranslations("common");
  const [saved, setSaved] = useState<EvidenceDetailResponse | undefined>(undefined);
  const target = saved ?? evidence;
  const schema = useMemo(
    () => createEvidenceFormSchema(t, { requireStagedFiles: !target }),
    [t, target]
  );
  const isPending = createEvidence.isPending || updateEvidence.isPending;
  const [stagedFiles, setStagedFiles] = useState<File[]>([]);

  const controlsQuery = useControls();
  // The control the picked drill ticket exercises; it stays a choice even
  // before the control list has loaded.
  const [drillControl, setDrillControl] = useState<EvidenceControl | null>(null);
  const controlOptions = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    for (const control of target?.controls ?? []) {
      byId.set(control.id, { value: control.id, label: `${control.key} · ${control.name}` });
    }
    if (drillControl) {
      byId.set(drillControl.id, {
        value: drillControl.id,
        label: `${drillControl.key} · ${drillControl.name}`,
      });
    }
    for (const control of controlsQuery.data?.data ?? []) {
      byId.set(control.id, { value: control.id, label: `${control.key} · ${control.name}` });
    }
    return [...byId.values()];
  }, [target?.controls, drillControl, controlsQuery.data?.data]);
  const typeOptions = useMemo(
    (): SelectOption[] =>
      CREATABLE_EVIDENCE_TYPES.map((value) => ({ value, label: tEvidence(`types.${value}`) })),
    [tEvidence]
  );

  const form = useForm<EvidenceFormInput, unknown, EvidenceFormValues>({
    resolver: zodResolver(schema),
    defaultValues: evidenceFormDefaults(evidence),
    mode: "onChange",
  });
  const type = useWatch({ control: form.control, name: "type" });
  const fileError = form.formState.errors.stagedFileCount?.message;

  // A ticket picked for one type is no choice for another (a drill evidence
  // takes drill tickets only), so a change of type clears the ticket.
  const previousType = useRef(type);
  useEffect(() => {
    if (previousType.current === type) return;
    previousType.current = type;
    form.setValue("ticketId", "", { shouldValidate: true });
  }, [type, form]);

  // Once the evidence exists its files upload straight to it, so the staged
  // file rule no longer applies; validate again under the new schema.
  useEffect(() => {
    if (saved) void form.trigger();
  }, [saved, form]);

  // A drill evidence must keep the control its drill ticket exercises, so the
  // control is preselected; the person can still add other controls.
  const handleDrillControl = useCallback(
    (picked: EvidenceControl) => {
      setDrillControl(picked);
      const controlIds = form.getValues("controlIds");
      const next = withDrillControl(controlIds, picked.id);
      if (next !== controlIds) {
        form.setValue("controlIds", next, { shouldDirty: true, shouldValidate: true });
      }
    },
    [form]
  );

  const handleStagedFilesChange = (files: File[]) => {
    setStagedFiles(files);
    form.setValue("stagedFileCount", files.length, { shouldValidate: true });
  };

  // A failed request is surfaced by the mutation's toast; the dialog then
  // stays open with the entered values, except after a stale save, which
  // refills it with the latest copy. A refused drill ticket is also marked
  // on the ticket field, where the reader picks another, as is a ticket
  // evidence citing a drill; a drill evidence without its drill's control is
  // marked on the controls field. A new evidence item
  // whose controls or files failed keeps editing the created item.
  const onError = (error: Error) => {
    const key = evidenceErrorKey(error);
    if (key === "drillTicketInvalid" || key === "ticketIsDrill") {
      form.setError("ticketId", { message: tEvidence(`errors.${key}`) });
    }
    if (key === "drillControlMissing") {
      form.setError("controlIds", { message: tEvidence("errors.drillControlMissing") });
    }
  };
  const onSubmit = (values: EvidenceFormValues) => {
    const onSuccess = ({ evidence: result, linkError, uploadError }: SavedEvidence) => {
      if (!linkError && !uploadError) {
        onClose();
        return;
      }
      if (uploadError) setStagedFiles([]);
      setSaved(result);
    };
    if (target) {
      const data = evidenceFormToUpdateRequest(values, target.version);
      updateEvidence.mutate({ evidenceId: target.id, data }, { onSuccess, onError });
      return;
    }
    createEvidence.mutate(
      {
        data: evidenceFormToRequest(values),
        controlIds: values.controlIds,
        stagedFiles: values.type === EvidenceType.FILE ? stagedFiles : [],
      },
      { onSuccess, onError }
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
          {citesTicket(type) && (
            // Keyed by type, so the search starts over when the picker narrows to drills.
            <TicketSourceField
              key={type}
              control={form.control}
              evidence={target}
              disabled={isPending}
              drill={type === EvidenceType.DRILL}
              onDrillControl={handleDrillControl}
            />
          )}
          {type === EvidenceType.BACKUP_RUN && (
            <BackupRunSourceField control={form.control} evidence={target} disabled={isPending} />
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
 * Kazan pull request link, a ticket, a drill ticket, a backup run, or files. Files picked
 * for a new item are uploaded right after it is created; on an existing one
 * they are uploaded at once.
 */
export function EvidenceDialog({ evidence, open, onOpenChange }: EvidenceDialogProps) {
  const tEvidence = useTranslations("compliance.evidence");
  const detailQuery = useEvidenceDetail(evidence?.id, { enabled: open });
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
        {evidence ? (
          <RegisterDetailLoader
            title={tEvidence("editTitle", { key: evidence.key })}
            query={detailQuery}
          >
            {(detail) => (
              // A new version, such as the one a stale save refetches, refills the form.
              <EvidenceForm
                key={`${detail.id}:${detail.version}`}
                evidence={detail}
                createEvidence={createEvidence}
                updateEvidence={updateEvidence}
                onClose={() => onOpenChange(false)}
              />
            )}
          </RegisterDetailLoader>
        ) : (
          <EvidenceForm
            createEvidence={createEvidence}
            updateEvidence={updateEvidence}
            onClose={() => onOpenChange(false)}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}
