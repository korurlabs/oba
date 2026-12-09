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
import { useDeleteControl } from "../hooks/use-controls";
import type { ControlListResponse } from "../schemas";

interface ControlDeleteDialogProps {
  /** The control to delete; kept after closing so the closing animation still names it. */
  control?: ControlListResponse;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Called once the control is deleted, such as to leave the deleted control's page. */
  onDeleted?: () => void;
}

/**
 * Confirms the deletion of a control. Deleting recalculates the score, so the
 * confirmation says so. A failure is reported by the mutation's error toast.
 */
export function ControlDeleteDialog({
  control,
  open,
  onOpenChange,
  onDeleted,
}: ControlDeleteDialogProps) {
  const t = useTranslations("compliance");
  const tCommon = useTranslations("common");
  const deleteControl = useDeleteControl();

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (deleteControl.isPending) return;
    onOpenChange(isOpen);
  };

  const handleConfirm = (event: React.MouseEvent) => {
    // The dialog stays open until the server answers.
    event.preventDefault();
    if (!control) return;
    deleteControl.mutate(control.id, {
      onSuccess: () => {
        onOpenChange(false);
        onDeleted?.();
      },
    });
  };

  return (
    <AlertDialog open={open} onOpenChange={handleOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{t("controls.deleteTitle")}</AlertDialogTitle>
          <AlertDialogDescription>
            {t("controls.deleteConfirm", { name: control?.name ?? "" })}
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={deleteControl.isPending}>
            {tCommon("cancel")}
          </AlertDialogCancel>
          <AlertDialogAction
            variant="destructive"
            disabled={deleteControl.isPending || !control}
            onClick={handleConfirm}
          >
            {t("controls.delete")}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
