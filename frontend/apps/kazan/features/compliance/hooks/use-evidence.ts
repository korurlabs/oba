"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import {
  ATTACHMENT_KEYS,
  StorageEntityType,
  uploadAttachments,
} from "@oba/shared/features/attachments";
import { createEvidence, deleteEvidence, listEvidence, updateEvidence } from "../api";
import { evidenceErrorKey } from "../lib/register-errors";
import type { Evidence, EvidenceListParams, EvidenceRequest } from "../schemas";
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
 * A new file evidence is saved in two steps: the evidence, then the files
 * picked before it existed. When the evidence is created and the upload
 * fails, it exists: the result carries it with the upload error, the toast
 * says that only the files failed, and the dialog switches to editing that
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

/** A created evidence item, and the error of its file upload when only that failed. */
export interface CreatedEvidence {
  evidence: Evidence;
  uploadError: Error | null;
}

interface CreateEvidenceVariables {
  data: EvidenceRequest;
  /** Files picked before the evidence existed, uploaded once it is created. */
  stagedFiles: File[];
}

export function useCreateEvidence() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");
  const showError = useEvidenceErrorToast();

  return useMutation({
    mutationFn: async ({
      data,
      stagedFiles,
    }: CreateEvidenceVariables): Promise<CreatedEvidence> => {
      const evidence = (await createEvidence(data)).data;
      if (!evidence) throw new Error(t("toast.saveError"));
      if (stagedFiles.length === 0) return { evidence, uploadError: null };
      try {
        await uploadAttachments(StorageEntityType.EVIDENCE, evidence.id, stagedFiles);
        return { evidence, uploadError: null };
      } catch (error) {
        return {
          evidence,
          uploadError: error instanceof Error ? error : new Error(String(error)),
        };
      }
    },
    onSuccess: ({ evidence, uploadError }) => {
      if (uploadError) {
        toast.warning(t("toast.filesFailed", { key: evidence.key }), {
          description: uploadError.message || t("toast.filesFailedHint"),
        });
      } else {
        toast.success(t("toast.created"));
      }
      void queryClient.invalidateQueries({
        queryKey: ATTACHMENT_KEYS.list(StorageEntityType.EVIDENCE, evidence.id),
      });
      return queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
    },
    onError: (error: Error) => showError(error, "toast.saveError"),
  });
}

export function useUpdateEvidence() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");
  const showError = useEvidenceErrorToast();

  return useMutation({
    mutationFn: ({ evidenceId, data }: { evidenceId: string; data: EvidenceRequest }) =>
      updateEvidence(evidenceId, data),
    onSuccess: () => {
      toast.success(t("toast.updated"));
      return queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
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
    onSuccess: () => {
      toast.success(t("toast.deleted"));
      return queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
    },
    onError: (error: Error) => showError(error, "toast.deleteError"),
  });
}
