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
import { ticketKeyHref } from "@/features/runbooks/lib/runbook-routes";
import { useDeletePlaybook } from "../hooks/use-playbooks";
import type { PlaybookUsage } from "../lib/playbook-errors";
import type { Playbook } from "../schemas";

/** The alert routes page, where a route's playbook is changed. */
const ALERT_ROUTES_HREF = "/settings/alerts";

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

/** One kind of user of the playbook, each a link to where it can be changed. */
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
 * Confirms the deletion of a playbook by its key. While open incident or
 * drill tickets, or alert routes, use the playbook the server refuses the
 * delete (409 `KAZ_STA_042`); the dialog then names them, each a link, and
 * offers only to close. Any other failure is reported by the error toast.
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

  // Each opening asks again: the tickets and routes may have moved on.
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
              label={t("inUse.alertRoutes")}
              keys={usage.alertRouteSystemKeys}
              hrefOf={() => ALERT_ROUTES_HREF}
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
