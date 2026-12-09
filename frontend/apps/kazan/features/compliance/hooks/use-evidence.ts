"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import {
  ATTACHMENT_KEYS,
  StorageEntityType,
  uploadAttachments,
} from "@oba/shared/features/attachments";
import { createEvidence, deleteEvidence, getEvidence, listEvidence, updateEvidence } from "../api";
import { showStaleToast } from "../lib/control-error-toast";
import { evidenceByKeyParams } from "../lib/compliance-detail-params";
import { evidenceErrorKey } from "../lib/register-errors";
import {
  EvidenceSortBy,
  SortDirection,
  type EvidenceCreateRequest,
  type EvidenceDetailResponse,
  type EvidenceListParams,
  type EvidenceUpdateRequest,
} from "../schemas";
import type { ApiResponse } from "@oba/shared/schema";
import { EVIDENCE_KEYS } from "./query-keys";

export { EVIDENCE_KEYS };

/** One stale-save toast at a time, however often the user retries the save. */
const EVIDENCE_STALE_TOAST_ID = "compliance-evidence-stale";

/** The organization's evidence, filtered and sorted on the server. */
export function useEvidenceList(params: EvidenceListParams, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: EVIDENCE_KEYS.list(params),
    queryFn: () => listEvidence(params),
    enabled: options?.enabled ?? true,
  });
}

/** The evidence item with exactly this key, case ignored: a list of at most one row. */
export function useEvidenceByKey(key: string) {
  return useEvidenceList(evidenceByKeyParams(key));
}

/** The evidence that supports one control, latest collected first; idle while there is no control. */
export function useEvidenceOfControl(controlId: string | undefined) {
  return useEvidenceList(
    { controlId, sortBy: EvidenceSortBy.collectedAt, sortDirection: SortDirection.desc },
    { enabled: !!controlId }
  );
}

/** One evidence item with its control ids and version, as an edit is based on; idle while there is no id. */
export function useEvidenceDetail(
  evidenceId: string | null | undefined,
  options?: { enabled?: boolean }
) {
  return useQuery({
    queryKey: EVIDENCE_KEYS.detail(evidenceId ?? ""),
    queryFn: () => getEvidence(evidenceId ?? ""),
    enabled: !!evidenceId && (options?.enabled ?? true),
  });
}

/*
 * Known refusals are named in the app's words; anything else falls back to
 * the server's message. A save refused as stale refetches the evidence at
 * once, so the open dialog refills with the version someone else stored.
 *
 * An edit stores the evidence and its controls in one write. A new item is
 * saved in steps: the evidence, then the controls it proves in an update
 * based on the version the create answered with (the create takes no
 * controls), then, for a file evidence, the files picked before it existed.
 * When the evidence is created and a later step fails, it exists: the result
 * carries it with the error of that step, the toast says exactly what
 * failed, and the dialog keeps editing that evidence, where files upload
 * straight to it, so a retry never creates a second one.
 */

function invalidateEvidence(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
}

function useEvidenceErrorToast() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");
  const tCompliance = useTranslations("compliance");
  return (error: Error, fallbackKey: "toast.saveError" | "toast.deleteError") => {
    const key = evidenceErrorKey(error);
    if (key === "stale") {
      const reload = () => void invalidateEvidence(queryClient);
      showStaleToast({
        id: EVIDENCE_STALE_TOAST_ID,
        message: t("errors.stale"),
        reloadLabel: tCompliance("toast.reload"),
        reload,
      });
      reload();
      return;
    }
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
    if (key === "notFound") void invalidateEvidence(queryClient);
  };
}

/** A saved evidence item, and the errors of the steps after the save that failed. */
export interface SavedEvidence {
  evidence: EvidenceDetailResponse;
  /** The controls were not stored. */
  linkError: Error | null;
  /** The staged files were not uploaded. */
  uploadError: Error | null;
}

function asError(error: unknown): Error {
  return error instanceof Error ? error : new Error(String(error));
}

/** The evidence of a write's response; a response without one counts as a failed save. */
function evidenceOf(
  response: ApiResponse<EvidenceDetailResponse>,
  message: string
): EvidenceDetailResponse {
  if (!response.data) throw new Error(message);
  return response.data;
}

/**
 * Stores the controls of an evidence item just created from `data`; without
 * controls there is nothing to write. The update is based on the version the
 * create answered with, so it is never refused as stale by the create just
 * before it.
 */
export async function linkControls(
  created: EvidenceDetailResponse,
  data: EvidenceCreateRequest,
  controlIds: string[]
): Promise<{ evidence: EvidenceDetailResponse; linkError: Error | null }> {
  if (controlIds.length === 0) return { evidence: created, linkError: null };
  try {
    const linked = await updateEvidence(created.id, {
      ...data,
      controlIds,
      version: created.version,
    });
    return { evidence: linked.data ?? created, linkError: null };
  } catch (error) {
    return { evidence: created, linkError: asError(error) };
  }
}

/** Reports a save: success, or saved with the controls or the files refused. */
function useSavedEvidenceToast() {
  const t = useTranslations("compliance.evidence");
  const tErrors = useTranslations("compliance.evidence.errors");
  return (
    { evidence, linkError, uploadError }: SavedEvidence,
    successKey: "toast.created" | "toast.updated"
  ) => {
    if (!linkError && !uploadError) {
      toast.success(t(successKey));
      return;
    }
    if (linkError) {
      const code = evidenceErrorKey(linkError);
      toast.warning(t("toast.controlsFailed", { key: evidence.key }), {
        description: code ? tErrors(code) : linkError.message,
      });
    }
    if (uploadError) {
      toast.warning(t("toast.filesFailed", { key: evidence.key }), {
        description: uploadError.message || t("toast.filesFailedHint"),
      });
    }
  };
}

interface CreateEvidenceVariables {
  data: EvidenceCreateRequest;
  /** The controls the evidence proves; empty stores none. */
  controlIds: string[];
  /** Files picked before the evidence existed, uploaded once it is created. */
  stagedFiles: File[];
}

export function useCreateEvidence() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");
  const showError = useEvidenceErrorToast();
  const showSaved = useSavedEvidenceToast();

  return useMutation({
    mutationFn: async ({
      data,
      controlIds,
      stagedFiles,
    }: CreateEvidenceVariables): Promise<SavedEvidence> => {
      const created = evidenceOf(await createEvidence(data), t("toast.saveError"));
      const { evidence, linkError } = await linkControls(created, data, controlIds);
      if (stagedFiles.length === 0) return { evidence, linkError, uploadError: null };
      try {
        await uploadAttachments(StorageEntityType.EVIDENCE, evidence.id, stagedFiles);
        return { evidence, linkError, uploadError: null };
      } catch (error) {
        return { evidence, linkError, uploadError: asError(error) };
      }
    },
    onSuccess: (saved) => {
      showSaved(saved, "toast.created");
      void queryClient.invalidateQueries({
        queryKey: ATTACHMENT_KEYS.list(StorageEntityType.EVIDENCE, saved.evidence.id),
      });
      return invalidateEvidence(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

interface UpdateEvidenceVariables {
  evidenceId: string;
  /** The fields and the full set of controls the evidence proves. */
  data: EvidenceUpdateRequest;
}

export function useUpdateEvidence() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");
  const showError = useEvidenceErrorToast();
  const showSaved = useSavedEvidenceToast();

  return useMutation({
    mutationFn: async ({ evidenceId, data }: UpdateEvidenceVariables): Promise<SavedEvidence> => {
      const evidence = evidenceOf(await updateEvidence(evidenceId, data), t("toast.saveError"));
      return { evidence, linkError: null, uploadError: null };
    },
    onSuccess: (saved) => {
      showSaved(saved, "toast.updated");
      return invalidateEvidence(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

export function useDeleteEvidence() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");
  const showError = useEvidenceErrorToast();

  return useMutation({
    mutationFn: (evidenceId: string) => deleteEvidence(evidenceId),
    onSuccess: (_, evidenceId) => {
      toast.success(t("toast.deleted"));
      queryClient.removeQueries({ queryKey: EVIDENCE_KEYS.detail(evidenceId) });
      return invalidateEvidence(queryClient);
    },
    onError: (error: Error) => showError(error, "toast.deleteError"),
  });
}
