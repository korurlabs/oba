import {
  BackupRunStatus,
  BackupSourceStatus,
  BackupSystem,
  type BackupRunStatus as RunStatus,
  type BackupSourceDetailResponse,
  type BackupSourceStatusReason,
  type BackupSourceStatus as Status,
  type BackupSystem as System,
} from "../schemas";

/*
 * The tone of each source status on its chip. HEALTHY is green,
 * NEEDS_ATTENTION amber, NO_BACKUPS a softer amber (nothing failed, but there
 * is no copy yet), FAILING red, and PENDING (not checked yet) the calm
 * neutral chip.
 */
const STATUS_CHIP_CLASS: Record<Status, string> = {
  [BackupSourceStatus.HEALTHY]:
    "border-green-600/40 text-green-700 dark:border-green-400/50 dark:text-green-400",
  [BackupSourceStatus.NEEDS_ATTENTION]:
    "border-amber-600/40 text-amber-700 dark:border-amber-400/50 dark:text-amber-400",
  [BackupSourceStatus.NO_BACKUPS]:
    "border-amber-500/30 text-amber-600/90 dark:border-amber-300/40 dark:text-amber-300/90",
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
    case BackupSourceStatus.NEEDS_ATTENTION:
    case BackupSourceStatus.NO_BACKUPS:
      return "warning";
    case BackupSourceStatus.FAILING:
      return "error";
    default:
      return "info";
  }
}

/**
 * The `backupRuns` message key of the sentence that says why a source holds
 * its status, such as "Backed up in the last 26 hours". Every reason has one.
 */
export function backupStatusReasonKey(
  reason: BackupSourceStatusReason
): `reasons.${BackupSourceStatusReason}` {
  return `reasons.${reason}`;
}

/**
 * The `backupRuns` message key of a source's type line, named after the
 * protected resource: "PostgreSQL database" or "File storage".
 */
export function backupSystemTypeKey(system: System): `types.${System}` {
  return `types.${system}`;
}

/** True for a storage account backed up by a vault, which has containers and protection layers. */
export function isStorageBlobSource(source: { system: System }): boolean {
  return source.system === BackupSystem.AZURE_STORAGE_BLOB;
}

/*
 * The tone of each run status on its chip: COMPLETED green, FAILED red, and
 * IN_PROGRESS the neutral chip, since nothing is wrong while Azure copies.
 */
const RUN_STATUS_CHIP_CLASS: Record<RunStatus, string> = {
  [BackupRunStatus.COMPLETED]:
    "border-green-600/40 text-green-700 dark:border-green-400/50 dark:text-green-400",
  [BackupRunStatus.FAILED]:
    "border-red-600/40 text-red-700 dark:border-red-400/50 dark:text-red-400",
  [BackupRunStatus.IN_PROGRESS]: "border-border text-muted-foreground",
};

export function backupRunStatusChipClass(status: RunStatus): string {
  return RUN_STATUS_CHIP_CLASS[status];
}

/** Message key of a failed run that Azure gave no code for, or whose code has no sentence. */
export const BACKUP_RUN_UNKNOWN_ERROR_KEY = "runErrors.unknown";

/**
 * The `backupRuns` message key of the plain sentence for a failed run's
 * Azure error code. Azure's codes are open-ended, so a code gets its own
 * sentence only once it has a message; `hasMessage` is the translator's
 * `t.has`, and any other code falls back to the generic sentence. The code
 * itself is shown next to it, so nothing is lost.
 */
export function backupRunErrorKey(
  errorCode: string | null | undefined,
  hasMessage: (key: string) => boolean
): string {
  if (!errorCode) return BACKUP_RUN_UNKNOWN_ERROR_KEY;
  const key = `runErrors.${errorCode}`;
  return hasMessage(key) ? key : BACKUP_RUN_UNKNOWN_ERROR_KEY;
}

/** An On or Off cell, or unknown (null) while Azure has not told. */
export function onOffKey(value: boolean | null): "on" | "off" | null {
  if (value === null) return null;
  return value ? "on" : "off";
}

/** The geo-redundancy cell: yes, no, or unknown while Azure has not told. */
export function geoRedundantKey(value: boolean | null): "yes" | "no" | null {
  if (value === null) return null;
  return value ? "yes" : "no";
}

/**
 * The protection layers of a storage account source, each on, off, or null
 * before the first check. A day count of null means the layer is off once
 * the source was checked; these are the layers the server's health rule
 * reads for PROTECTION_OFF.
 */
export type StorageBlobProtection = {
  /** Off-site layer: the vault's daily copy. */
  vaultCopy: boolean | null;
  /** Built-in recovery: roll the account back to any moment in the window. */
  pointInTimeRestore: boolean | null;
  /** Built-in recovery: earlier versions of each file. */
  versioning: boolean | null;
  /** Built-in recovery: deleted files stay in the recycle bin for a while. */
  blobSoftDelete: boolean | null;
  /** Built-in recovery: deleted containers stay recoverable for a while. */
  containerSoftDelete: boolean | null;
};

export function storageBlobProtection(source: BackupSourceDetailResponse): StorageBlobProtection {
  // Before the first successful check nothing is known, so every layer is unknown, not off.
  const checked = source.vaultCopyEnabled !== null || source.versioningEnabled !== null;
  const daysOn = (days: number | null): boolean | null => (checked ? days !== null : null);
  return {
    vaultCopy: source.vaultCopyEnabled,
    pointInTimeRestore: daysOn(source.pointInTimeRestoreDays),
    versioning: source.versioningEnabled,
    blobSoftDelete: daysOn(source.blobSoftDeleteDays),
    containerSoftDelete: daysOn(source.containerSoftDeleteDays),
  };
}
