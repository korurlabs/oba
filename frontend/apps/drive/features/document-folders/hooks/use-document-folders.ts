"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { DOCUMENT_KEYS } from "@oba/shared/features/documents/hooks/query-keys";
import { documentErrorText } from "@oba/shared/features/documents/lib/document-error";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import {
  assignDocumentFolder,
  createDocumentFolder,
  deleteDocumentFolder,
  listDocumentFolders,
  moveDocumentFolder,
  renameDocumentFolder,
} from "../api";
import type {
  DocumentFolderAssignRequest,
  DocumentFolderCreateRequest,
  DocumentFolderMoveRequest,
  DocumentFolderRenameRequest,
} from "../schemas";
import { DOCUMENT_FOLDER_KEYS } from "./query-keys";

export { DOCUMENT_FOLDER_KEYS };

/** Every folder of the organization, flat; waits for the organization. */
export function useDocumentFolders() {
  const organizationId = useOrganizationId();
  return useQuery({
    queryKey: DOCUMENT_FOLDER_KEYS.list(organizationId ?? ""),
    queryFn: () => listDocumentFolders(),
    enabled: !!organizationId,
  });
}

/**
 * A folder change refreshes the folders and every document query of the
 * organization: the document lists are narrowed by folder and the folder
 * rows carry their document counts.
 */
function useInvalidateFoldersAndDocuments() {
  const queryClient = useQueryClient();
  const organizationId = useOrganizationId();
  return () => {
    if (organizationId) {
      void queryClient.invalidateQueries({ queryKey: DOCUMENT_FOLDER_KEYS.all(organizationId) });
      void queryClient.invalidateQueries({ queryKey: DOCUMENT_KEYS.all(organizationId) });
    }
  };
}

export function useCreateDocumentFolder() {
  const invalidate = useInvalidateFoldersAndDocuments();
  const t = useTranslations("documents");

  return useMutation({
    mutationFn: (data: DocumentFolderCreateRequest) => createDocumentFolder(data),
    onSuccess: () => {
      toast.success(t("folders.toast.created"));
      invalidate();
    },
    onError: (error: unknown) => {
      toast.error(documentErrorText(error, t, "folders.toast.saveError"));
    },
  });
}

export function useRenameDocumentFolder() {
  const invalidate = useInvalidateFoldersAndDocuments();
  const t = useTranslations("documents");

  return useMutation({
    mutationFn: ({ folderId, data }: { folderId: string; data: DocumentFolderRenameRequest }) =>
      renameDocumentFolder(folderId, data),
    onSuccess: () => {
      toast.success(t("folders.toast.renamed"));
      invalidate();
    },
    onError: (error: unknown) => {
      toast.error(documentErrorText(error, t, "folders.toast.saveError"));
    },
  });
}

export function useMoveDocumentFolder() {
  const invalidate = useInvalidateFoldersAndDocuments();
  const t = useTranslations("documents");

  return useMutation({
    mutationFn: ({ folderId, data }: { folderId: string; data: DocumentFolderMoveRequest }) =>
      moveDocumentFolder(folderId, data),
    onSuccess: () => {
      toast.success(t("folders.toast.moved"));
      invalidate();
    },
    onError: (error: unknown) => {
      toast.error(documentErrorText(error, t, "folders.toast.moveError"));
    },
  });
}

/**
 * Folders have no detail query, so there is no detail key to remove before
 * refreshing. A refusal is shown by the confirmation dialog that started the
 * delete, so it is not shown a second time as a toast.
 */
export function useDeleteDocumentFolder() {
  const invalidate = useInvalidateFoldersAndDocuments();
  const t = useTranslations("documents");

  return useMutation({
    mutationFn: (folderId: string) => deleteDocumentFolder(folderId),
    onSuccess: () => {
      toast.success(t("folders.toast.deleted"));
      invalidate();
    },
    onError: (error: unknown) => console.warn("[document-folders] Delete refused", error),
  });
}

/** Files a document in a folder or at the root; the detail is refreshed with the lists. */
export function useAssignDocumentFolder() {
  const invalidate = useInvalidateFoldersAndDocuments();
  const t = useTranslations("documents");

  return useMutation({
    mutationFn: ({ documentId, data }: { documentId: string; data: DocumentFolderAssignRequest }) =>
      assignDocumentFolder(documentId, data),
    onSuccess: () => {
      toast.success(t("folders.toast.documentMoved"));
      invalidate();
    },
    onError: (error: unknown) => {
      toast.error(documentErrorText(error, t, "folders.toast.moveError"));
    },
  });
}
