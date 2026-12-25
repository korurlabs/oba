"use client";

import { useTranslations } from "next-intl";
import { ConfirmDialog } from "@oba/ui/sky/confirm-dialog";
import { documentErrorText } from "@oba/shared/features/documents/lib/document-error";
import { useDeleteDocumentFolder, useDocumentFolders } from "../hooks/use-document-folders";
import { childrenOf } from "../lib/folder-tree";
import type { DocumentFolder } from "../schemas";

export interface FolderDeleteDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  folder: DocumentFolder;
}

/**
 * Asks before an empty folder is deleted. The server refuses a folder that
 * still holds folders or documents, so the dialog says so up front and holds
 * the button back; a refusal that still comes, as when someone filed a
 * document meanwhile, keeps the dialog open with the reason shown.
 */
export function FolderDeleteDialog({ open, onOpenChange, folder }: FolderDeleteDialogProps) {
  const t = useTranslations("documents");
  const folders = useDocumentFolders();
  const deleteFolder = useDeleteDocumentFolder();

  const subfolderCount = childrenOf(folders.data?.data ?? [], folder.id).length;
  const isEmpty = subfolderCount === 0 && folder.documentCount === 0;
  const isPending = deleteFolder.isPending;

  return (
    <ConfirmDialog
      open={open}
      onOpenChange={(next) => !isPending && onOpenChange(next)}
      title={t("folders.delete.title", { name: folder.name })}
      description={
        isEmpty
          ? t("folders.delete.description")
          : t("folders.delete.notEmpty", {
              folders: subfolderCount,
              documents: folder.documentCount,
            })
      }
      confirmLabel={isPending ? t("detail.deleting") : t("folders.delete.confirm")}
      cancelLabel={t("form.cancel")}
      destructive
      confirmDisabled={!isEmpty || isPending}
      onConfirm={() => deleteFolder.mutateAsync(folder.id)}
      describeError={(error) => documentErrorText(error, t, "folders.toast.deleteError")}
    />
  );
}
