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

interface RegisterDeleteDialogProps {
  title: string;
  /** Names the item by its key, so the reader sees what goes. */
  description: string;
  open: boolean;
  isPending: boolean;
  onOpenChange: (open: boolean) => void;
  onConfirm: () => void;
  /**
   * Replaces the delete action, for an item the server refused to delete:
   * the description then says why, and this action offers what to do instead.
   */
  alternative?: { label: string; onSelect: () => void };
}

/**
 * Confirms the deletion of an asset, risk or evidence item. The dialog stays
 * open until the server answers; a failure is reported by the mutation's
 * error toast, or, for a refusal the caller explains, in the dialog itself
 * with an alternative action.
 */
export function RegisterDeleteDialog({
  title,
  description,
  open,
  isPending,
  onOpenChange,
  onConfirm,
  alternative,
}: RegisterDeleteDialogProps) {
  const tCommon = useTranslations("common");

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <AlertDialog open={open} onOpenChange={handleOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{title}</AlertDialogTitle>
          <AlertDialogDescription>{description}</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={isPending}>{tCommon("cancel")}</AlertDialogCancel>
          {alternative ? (
            <AlertDialogAction
              onClick={(event) => {
                event.preventDefault();
                alternative.onSelect();
              }}
            >
              {alternative.label}
            </AlertDialogAction>
          ) : (
            <AlertDialogAction
              variant="destructive"
              disabled={isPending}
              onClick={(event) => {
                event.preventDefault();
                onConfirm();
              }}
            >
              {tCommon("delete")}
            </AlertDialogAction>
          )}
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
