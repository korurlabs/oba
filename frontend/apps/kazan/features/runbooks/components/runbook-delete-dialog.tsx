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
import { playbookKeyHref } from "@/features/playbooks/lib/playbook-routes";
import { useDeleteRunbook } from "../hooks/use-runbooks";
import type { RunbookUsage } from "../lib/runbook-errors";
import { ticketKeyHref } from "../lib/runbook-routes";
import type { Runbook } from "../schemas";

interface RunbookDeleteDialogProps {
  /** The runbook to delete; kept after closing so the closing animation still names it. */
  runbook?: Pick<Runbook, "id" | "key" | "title">;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Called once the server has deleted the runbook. */
  onDeleted?: () => void;
}

interface UsageListProps {
  label: string;
  keys: string[];
  hrefOf: (key: string) => string;
}

/** One kind of key that still uses the runbook, each a link to where it can be changed. */
function UsageList({ label, keys, hrefOf }: UsageListProps) {
  if (keys.length === 0) return null;
  return (
    <div className="flex flex-col gap-1">
      <span className="text-muted-foreground text-xs font-medium">{label}</span>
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
 * Confirms the deletion of a runbook by its key. While open drill tickets,
 * vulnerabilities or playbooks use the runbook the server refuses the delete; the dialog
 * then names them, each a link, and offers only to close, since they must be
 * pointed at another runbook first. Any other failure is reported by the
 * mutation's error toast.
 */
export function RunbookDeleteDialog({
  runbook,
  open,
  onOpenChange,
  onDeleted,
}: RunbookDeleteDialogProps) {
  const t = useTranslations("runbooks");
  const tCommon = useTranslations("common");
  const [usage, setUsage] = useState<RunbookUsage | null>(null);
  const deleteRunbook = useDeleteRunbook({ onRefusedInUse: setUsage });

  // Each opening asks again: the tickets and vulnerabilities may have moved
  // on. Reset while rendering the opening, so the old refusal never shows.
  const [wasOpen, setWasOpen] = useState(open);
  if (open !== wasOpen) {
    setWasOpen(open);
    if (open) setUsage(null);
  }

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (deleteRunbook.isPending) return;
    onOpenChange(isOpen);
  };

  const handleConfirm = (event: React.MouseEvent) => {
    // The dialog stays open until the server answers.
    event.preventDefault();
    if (!runbook) return;
    deleteRunbook.mutate(runbook.id, {
      onSuccess: () => {
        onOpenChange(false);
        onDeleted?.();
      },
    });
  };

  const key = runbook?.key ?? "";

  return (
    <AlertDialog open={open} onOpenChange={handleOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{t("deleteTitle", { key })}</AlertDialogTitle>
          <AlertDialogDescription>
            {usage
              ? t("inUse.description", { key })
              : t("deleteConfirm", { key, title: runbook?.title ?? "" })}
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
            <UsageList
              label={t("inUse.playbooks")}
              keys={usage.playbookKeys}
              hrefOf={playbookKeyHref}
            />
          </div>
        )}
        <AlertDialogFooter>
          <AlertDialogCancel disabled={deleteRunbook.isPending}>
            {usage ? tCommon("back") : tCommon("cancel")}
          </AlertDialogCancel>
          {!usage && (
            <AlertDialogAction
              variant="destructive"
              disabled={deleteRunbook.isPending || !runbook}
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
