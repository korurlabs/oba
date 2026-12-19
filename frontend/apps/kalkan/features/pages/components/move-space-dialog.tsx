"use client";

import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";

interface MoveSpaceDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** The title of the space being moved, as the reader sees it. */
  space: string;
  /** The title of the page it would go under. */
  target: string;
  onConfirm: () => void;
}

/**
 * Asks before a space goes under a page. The space then stops being a space,
 * and the server merges its access rules into the target's space, so
 * everyone with access there can see its pages afterwards: a change the
 * reader should not make by a stray drag.
 */
export function MoveSpaceDialog({
  open,
  onOpenChange,
  space,
  target,
  onConfirm,
}: MoveSpaceDialogProps) {
  const t = useTranslations("sidebar.moveSpaceDialog");

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t("title", { space })}</DialogTitle>
          <DialogDescription>{t("description", { space, target })}</DialogDescription>
        </DialogHeader>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            {t("cancel")}
          </Button>
          <Button onClick={onConfirm}>{t("confirm")}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
