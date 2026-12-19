"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useTranslations } from "next-intl";
import { cn } from "@/lib/utils";
import { backupStatusChipClass } from "../lib/backup-status";
import type { BackupSourceStatus } from "../schemas";

/** A source's status as a read-only chip in its tone. */
export function BackupStatusChip({
  status,
  className,
}: {
  status: BackupSourceStatus;
  className?: string;
}) {
  const t = useTranslations("backupRuns");
  return (
    <Badge variant="outline" className={cn(backupStatusChipClass(status), className)}>
      {t(`statuses.${status}`)}
    </Badge>
  );
}
