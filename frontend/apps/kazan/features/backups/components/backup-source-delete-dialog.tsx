"use client";

import { useTranslations } from "next-intl";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { useDeleteBackupSource } from "../hooks/use-backups";
import type { BackupSourceListResponse } from "../schemas";

interface BackupSourceDeleteDialogProps {
  /** The source to delete; kept after closing so the closing animation still names it. */
  source?: BackupSourceListResponse;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onDeleted?: (source: BackupSourceListResponse) => void;
}

/**
 * Confirms the deletion of a backup source. Its runs go with it, so the
 * confirmation says so. A failure is reported by the mutation's error toast.
 */
export function BackupSourceDeleteDialog({
  source,
  open,
  onOpenChange,
  onDeleted,
}: BackupSourceDeleteDialogProps) {
  const t = useTranslations("backupRuns");
  const tCommon = useTranslations("common");
  const deleteSource = useDeleteBackupSource();

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (deleteSource.isPending) return;
    onOpenChange(isOpen);
  };

  const handleConfirm = (event: React.MouseEvent) => {
    // The dialog stays open until the server answers.
    event.preventDefault();
    if (!source) return;
    deleteSource.mutate(source.id, {
      onSuccess: () => {
        onDeleted?.(source);
        onOpenChange(false);
      },
    });
  };

  return (
    <AlertDialog open={open} onOpenChange={handleOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{t("sources.deleteTitle")}</AlertDialogTitle>
          <AlertDialogDescription>
            {t("sources.deleteConfirm", { name: source?.name ?? "" })}
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={deleteSource.isPending}>
            {tCommon("cancel")}
          </AlertDialogCancel>
          <AlertDialogAction
            variant="destructive"
            disabled={deleteSource.isPending || !source}
            onClick={handleConfirm}
          >
            {t("sources.delete")}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
