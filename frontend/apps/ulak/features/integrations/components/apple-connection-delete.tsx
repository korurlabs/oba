"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { Trash2 } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { useDeleteAppleConnection } from "../hooks/use-apple-connections";
import type { AppleConnection } from "../schemas";

interface AppleConnectionDeleteProps {
  organizationId: string;
  connection: AppleConnection;
}

/**
 * Deletes the connection after a confirmation. The connection holds the
 * device CA and the FileVault escrow key, which cannot be made again, so the
 * admin confirms first; while a Mac is enrolled the API refuses and the toast
 * gives the reason.
 */
export function AppleConnectionDelete({ organizationId, connection }: AppleConnectionDeleteProps) {
  const t = useTranslations("integrations.apple.delete");
  const remove = useDeleteAppleConnection(organizationId);
  const [confirmOpen, setConfirmOpen] = useState(false);

  return (
    <section className="flex flex-col items-start gap-3" aria-labelledby="apple-delete-title">
      <div className="flex flex-col gap-1">
        <h3 id="apple-delete-title" className="text-base font-medium">
          {t("title")}
        </h3>
        <p className="text-muted-foreground text-sm">{t("description")}</p>
      </div>
      <Button
        size="sm"
        variant="destructive"
        disabled={remove.isPending}
        onClick={() => setConfirmOpen(true)}
      >
        <Trash2 aria-hidden="true" />
        {remove.isPending ? t("deleting") : t("delete")}
      </Button>

      <Dialog open={confirmOpen} onOpenChange={setConfirmOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>{t("confirmTitle")}</DialogTitle>
            <DialogDescription>{t("confirmDescription")}</DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <DialogClose asChild>
              <Button variant="outline">{t("cancel")}</Button>
            </DialogClose>
            <DialogClose asChild>
              <Button variant="destructive" onClick={() => remove.mutate(connection.id)}>
                {t("delete")}
              </Button>
            </DialogClose>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </section>
  );
}
