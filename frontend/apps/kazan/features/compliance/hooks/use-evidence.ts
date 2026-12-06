"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import {
  ATTACHMENT_KEYS,
  StorageEntityType,
  uploadAttachments,
} from "@oba/shared/features/attachments";
import {
  createEvidence,
  deleteEvidence,
  listEvidence,
  setEvidenceControls,
  updateEvidence,
} from "../api";
import { evidenceErrorKey } from "../lib/register-errors";
import type {
  Evidence,
  EvidenceCreateRequest,
  EvidenceListParams,
  EvidenceUpdateRequest,
} from "../schemas";
import type { ApiResponse } from "@oba/shared/schema";
import { EVIDENCE_KEYS } from "./query-keys";

export { EVIDENCE_KEYS };

/** The organization's evidence, filtered and sorted on the server. */
export function useEvidenceList(params: EvidenceListParams) {
  return useQuery({
    queryKey: EVIDENCE_KEYS.list(params),
    queryFn: () => listEvidence(params),
  });
}

/*
 * Known refusals are named in the app's words; anything else falls back to
 * the server's message.
 *
 * Evidence is saved in steps: the evidence, then the controls it proves
 * through their own endpoint, then, for a new file evidence, the files
 * picked before it existed. When the evidence is saved and a later step
 * fails, it exists: the result carries it with the error of that step, the
 * toast says exactly what failed, and the dialog keeps editing that
 * evidence, where files upload straight to it, so a retry never creates a
 * second one.
 */

function useEvidenceErrorToast() {
  const t = useTranslations("compliance.evidence");
  return (error: Error, fallbackKey: "toast.saveError" | "toast.deleteError") => {
    const key = evidenceErrorKey(error);
    toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
  };
}

/** A saved evidence item, and the errors of the steps after the save that failed. */
export interface SavedEvidence {
  evidence: Evidence;
  /** The controls were not stored. */
  linkError: Error | null;
  /** The staged files were not uploaded. */
  uploadError: Error | null;
}

function asError(error: unknown): Error {
  return error instanceof Error ? error : new Error(String(error));
}

/** The evidence of a write's response; a response without one counts as a failed save. */
function evidenceOf(response: ApiResponse<Evidence>, message: string): Evidence {
  if (!response.data) throw new Error(message);
  return response.data;
}

/**
 * Stores the controls of a saved evidence item; null leaves them unchanged.
 * The link sends the version the save answered with, so it is never refused
 * as stale by the save just before it.
 */
export async function linkControls(
  saved: Evidence,
  controlIds: string[] | null
): Promise<{ evidence: Evidence; linkError: Error | null }> {
  if (controlIds === null) return { evidence: saved, linkError: null };
  try {
    const linked = await setEvidenceControls(saved.id, { controlIds, version: saved.version });
    return { evidence: linked.data ?? saved, linkError: null };
  } catch (error) {
    return { evidence: saved, linkError: asError(error) };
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
  /** The controls the evidence proves; null or empty stores none. */
  controlIds: string[] | null;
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
      const { evidence, linkError } = await linkControls(
        created,
        controlIds && controlIds.length > 0 ? controlIds : null
      );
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
      return queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

interface UpdateEvidenceVariables {
  evidenceId: string;
  data: EvidenceUpdateRequest;
  /** The controls the evidence proves, or null to leave them unchanged. */
  controlIds: string[] | null;
}

export function useUpdateEvidence() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");
  const showError = useEvidenceErrorToast();
  const showSaved = useSavedEvidenceToast();

  return useMutation({
    mutationFn: async ({
      evidenceId,
      data,
      controlIds,
    }: UpdateEvidenceVariables): Promise<SavedEvidence> => {
      const updated = evidenceOf(await updateEvidence(evidenceId, data), t("toast.saveError"));
      const { evidence, linkError } = await linkControls(updated, controlIds);
      return { evidence, linkError, uploadError: null };
    },
    onSuccess: (saved) => {
      showSaved(saved, "toast.updated");
      return queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
    },
    onError: (error: Error) => {
      showError(error, "toast.saveError");
      if (evidenceErrorKey(error) === "notFound") {
        void queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
      }
    },
  });
}

export function useDeleteEvidence() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");
  const showError = useEvidenceErrorToast();

  return useMutation({
    mutationFn: (evidenceId: string) => deleteEvidence(evidenceId),
    onSuccess: () => {
      toast.success(t("toast.deleted"));
      return queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
    },
    onError: (error: Error) => {
      showError(error, "toast.deleteError");
      if (evidenceErrorKey(error) === "notFound") {
        void queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
      }
    },
  });
}
