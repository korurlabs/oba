"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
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
import { vulnerabilityKeyHref } from "@/features/compliance/lib/compliance-routes";
import { useDeletePlaybook } from "../hooks/use-playbooks";
import type { PlaybookUsage } from "../lib/playbook-errors";
import { ticketKeyHref } from "../lib/playbook-routes";
import type { Playbook } from "../schemas";

interface PlaybookDeleteDialogProps {
  /** The playbook to delete; kept after closing so the closing animation still names it. */
  playbook?: Pick<Playbook, "id" | "key" | "title">;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Called once the server has deleted the playbook. */
  onDeleted?: () => void;
}

interface UsageListProps {
  label: string;
  keys: string[];
  hrefOf: (key: string) => string;
}

/** One kind of key that still uses the playbook, each a link to where it can be changed. */
function UsageList({ label, keys, hrefOf }: UsageListProps) {
  if (keys.length === 0) return null;
  return (
    <div className="flex flex-col gap-1">
      <span className="kazan-grid-label">{label}</span>
      <ul className="flex flex-wrap gap-x-3 gap-y-1">
        {keys.map((key) => (
          <li key={key}>
            <Link
              href={hrefOf(key)}
              className="text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline"
            >
              {key}
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}

/**
 * Confirms the deletion of a playbook by its key. While open drill tickets or
 * vulnerabilities use the playbook the server refuses the delete; the dialog
 * then names them, each a link, and offers only to close, since they must be
 * pointed at another playbook first. Any other failure is reported by the
 * mutation's error toast.
 */
export function PlaybookDeleteDialog({
  playbook,
  open,
  onOpenChange,
  onDeleted,
}: PlaybookDeleteDialogProps) {
  const t = useTranslations("playbooks");
  const tCommon = useTranslations("common");
  const [usage, setUsage] = useState<PlaybookUsage | null>(null);
  const deletePlaybook = useDeletePlaybook({ onRefusedInUse: setUsage });

  // Each opening asks again: the tickets and vulnerabilities may have moved
  // on. Reset while rendering the opening, so the old refusal never shows.
  const [wasOpen, setWasOpen] = useState(open);
  if (open !== wasOpen) {
    setWasOpen(open);
    if (open) setUsage(null);
  }

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (deletePlaybook.isPending) return;
    onOpenChange(isOpen);
  };

  const handleConfirm = (event: React.MouseEvent) => {
    // The dialog stays open until the server answers.
    event.preventDefault();
    if (!playbook) return;
    deletePlaybook.mutate(playbook.id, {
      onSuccess: () => {
        onOpenChange(false);
        onDeleted?.();
      },
    });
  };

  const key = playbook?.key ?? "";

  return (
    <AlertDialog open={open} onOpenChange={handleOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{t("deleteTitle", { key })}</AlertDialogTitle>
          <AlertDialogDescription>
            {usage
              ? t("inUse.description", { key })
              : t("deleteConfirm", { key, title: playbook?.title ?? "" })}
          </AlertDialogDescription>
        </AlertDialogHeader>
        {usage && (
          <div className="flex flex-col gap-3" role="status">
            <UsageList label={t("inUse.tickets")} keys={usage.ticketKeys} hrefOf={ticketKeyHref} />
            <UsageList
              label={t("inUse.vulnerabilities")}
              keys={usage.vulnerabilityKeys}
              hrefOf={vulnerabilityKeyHref}
            />
          </div>
        )}
        <AlertDialogFooter>
          <AlertDialogCancel disabled={deletePlaybook.isPending}>
            {usage ? tCommon("back") : tCommon("cancel")}
          </AlertDialogCancel>
          {!usage && (
            <AlertDialogAction
              variant="destructive"
              disabled={deletePlaybook.isPending || !playbook}
              onClick={handleConfirm}
            >
              {t("delete")}
            </AlertDialogAction>
          )}
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
