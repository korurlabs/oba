"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useQueryStates } from "nuqs";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import {
  ATTACHMENT_KEYS,
  StorageEntityType,
  uploadAttachments,
} from "@oba/shared/features/attachments";
import { createEvidence, deleteEvidence, listEvidence, updateEvidence } from "../api";
import type { EvidenceListParams, EvidenceRequest } from "../schemas";
import { EVIDENCE_KEYS } from "./query-keys";
import { evidenceFilterParams } from "./register-filter-params";

export { EVIDENCE_KEYS };

/** The search, type filter and sort of the Evidence page, from the URL. */
export function useEvidenceFilterParams() {
  return useQueryStates(evidenceFilterParams);
}

/** The organization's evidence, filtered and sorted on the server. */
export function useEvidenceList(params: EvidenceListParams) {
  return useQuery({
    queryKey: EVIDENCE_KEYS.list(params),
    queryFn: () => listEvidence(params),
  });
}

interface SaveEvidenceVariables {
  /** The evidence to update; absent on create. */
  evidenceId?: string;
  data: EvidenceRequest;
  /** Files picked before a file evidence existed, uploaded once it is created. */
  stagedFiles: File[];
}

/**
 * Creates or updates an evidence item. A new file evidence uploads its staged
 * files right after the create, so the user sees one save. A failure is
 * reported with the server's own message.
 */
export function useSaveEvidence() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");

  return useMutation({
    mutationFn: async ({ evidenceId, data, stagedFiles }: SaveEvidenceVariables) => {
      const saved = evidenceId
        ? await updateEvidence(evidenceId, data)
        : await createEvidence(data);
      const savedId = saved.data?.id;
      if (savedId && stagedFiles.length > 0) {
        await uploadAttachments(StorageEntityType.EVIDENCE, savedId, stagedFiles);
        void queryClient.invalidateQueries({
          queryKey: ATTACHMENT_KEYS.list(StorageEntityType.EVIDENCE, savedId),
        });
      }
      return saved;
    },
    onSuccess: (_data, { evidenceId }) => {
      toast.success(evidenceId ? t("toast.updated") : t("toast.created"));
      return queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
    },
    onError: (error: Error) => {
      toast.error(error.message || t("toast.saveError"));
      // A create may have gone through before the upload failed.
      void queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
    },
  });
}

export function useDeleteEvidence() {
  const queryClient = useQueryClient();
  const t = useTranslations("compliance.evidence");

  return useMutation({
    mutationFn: (evidenceId: string) => deleteEvidence(evidenceId),
    onSuccess: () => {
      toast.success(t("toast.deleted"));
      return queryClient.invalidateQueries({ queryKey: EVIDENCE_KEYS.all });
    },
    onError: (error: Error) => toast.error(error.message || t("toast.deleteError")),
  });
}
