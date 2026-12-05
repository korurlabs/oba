import { BackupSourceStatus, type BackupSourceStatus as Status } from "../schemas";

/*
 * The tone of each source status on its chip. HEALTHY is green, STALE amber,
 * FAILING red, and PENDING (not checked yet) the calm neutral chip.
 */
const STATUS_CHIP_CLASS: Record<Status, string> = {
  [BackupSourceStatus.HEALTHY]:
    "border-green-600/40 text-green-700 dark:border-green-400/50 dark:text-green-400",
  [BackupSourceStatus.STALE]:
    "border-amber-600/40 text-amber-700 dark:border-amber-400/50 dark:text-amber-400",
  [BackupSourceStatus.FAILING]:
    "border-red-600/40 text-red-700 dark:border-red-400/50 dark:text-red-400",
  [BackupSourceStatus.PENDING]: "border-border text-muted-foreground",
};

export function backupStatusChipClass(status: Status): string {
  return STATUS_CHIP_CLASS[status];
}

/** The sync result is good news only for HEALTHY; a toast shows the rest as a warning or error. */
export function backupStatusTone(status: Status): "success" | "warning" | "error" | "info" {
  switch (status) {
    case BackupSourceStatus.HEALTHY:
      return "success";
    case BackupSourceStatus.STALE:
      return "warning";
    case BackupSourceStatus.FAILING:
      return "error";
    default:
      return "info";
  }
}

/** The geo-redundancy cell: yes, no, or unknown while Azure has not told. */
export function geoRedundantKey(value: boolean | null): "yes" | "no" | null {
  if (value === null) return null;
  return value ? "yes" : "no";
}
