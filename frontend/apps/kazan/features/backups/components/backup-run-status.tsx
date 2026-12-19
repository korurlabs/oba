"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useTranslations } from "next-intl";
import { cn } from "@/lib/utils";
import { backupRunErrorKey, backupRunStatusChipClass } from "../lib/backup-status";
import { BackupRunStatus, type BackupRunListResponse } from "../schemas";

/**
 * A run's status as a chip in its tone. A failed run also says in plain words
 * what went wrong and shows Azure's code below, so a code without its own
 * sentence still reaches whoever looks it up in Azure.
 */
export function BackupRunStatusCell({
  run,
  className,
}: {
  run: Pick<BackupRunListResponse, "status" | "errorCode">;
  className?: string;
}) {
  const t = useTranslations("backupRuns");
  const isFailed = run.status === BackupRunStatus.FAILED;
  return (
    <div className={cn("flex min-w-0 flex-col items-start gap-1 py-1", className)}>
      <Badge variant="outline" className={backupRunStatusChipClass(run.status)}>
        {t(`runStatuses.${run.status}`)}
      </Badge>
      {isFailed && (
        <span className="text-destructive text-xs">
          {t(backupRunErrorKey(run.errorCode, t.has))}
        </span>
      )}
      {isFailed && run.errorCode && (
        <span className="text-muted-foreground block max-w-full truncate font-mono text-[11px]">
          {run.errorCode}
        </span>
      )}
    </div>
  );
}
