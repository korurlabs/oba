"use client";

import type { MouseEvent } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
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
import { buttonVariants } from "@oba/ui/sky/button";
import { useDeleteChatSpace } from "../hooks/use-chat-space-mutations";
import type { ChatSpaceResponse } from "../schemas";

interface ChatSpaceDeleteDialogProps {
  space: ChatSpaceResponse;
  open: boolean;
  onClose: () => void;
  onDeleted: () => void;
}

/** Confirms deleting an empty space for everyone (OWNER and ADMIN). */
export function ChatSpaceDeleteDialog({ space, open, onClose, onDeleted }: ChatSpaceDeleteDialogProps) {
  const t = useTranslations("chat.spaces.dialog");
  const tCommon = useTranslations("common");
  const deleteSpace = useDeleteChatSpace();

  const confirm = (event: MouseEvent) => {
    // Kept open until the server answers, so the admin can try again after a failure, which the hook shows.
    event.preventDefault();
    deleteSpace.mutate(space.id, {
      onSuccess: () => {
        toast.success(t("deleted", { name: space.name }));
        onDeleted();
      },
    });
  };

  return (
    <AlertDialog open={open} onOpenChange={(next) => !next && !deleteSpace.isPending && onClose()}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{t("deleteTitle", { name: space.name })}</AlertDialogTitle>
          <AlertDialogDescription>{t("deleteDescription")}</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={deleteSpace.isPending}>{tCommon("cancel")}</AlertDialogCancel>
          <AlertDialogAction
            className={buttonVariants({ variant: "destructive" })}
            disabled={deleteSpace.isPending}
            onClick={confirm}
          >
            {t("delete")}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
