import { isApiError } from "@oba/shared/api/axios";
import { BACKUP_ERROR_CODES } from "../schemas";

/** The `backupRuns.errors` keys a refused backup call can map to. */
export type BackupErrorKey = keyof typeof BACKUP_ERROR_CODES;

const KEY_BY_CODE: ReadonlyMap<string, BackupErrorKey> = new Map(
  (Object.entries(BACKUP_ERROR_CODES) as [BackupErrorKey, readonly string[]][]).flatMap(
    ([key, codes]) => codes.map((code) => [code, key] as const)
  )
);

/** The `backupRuns.errors` key of an error code, or null for a code the client does not know. */
export function backupErrorKeyOfCode(code: string | null | undefined): BackupErrorKey | null {
  if (!code) return null;
  return KEY_BY_CODE.get(code) ?? null;
}

/**
 * The `backupRuns.errors` key of a refused backup call, or null for any
 * other failure, which the caller reports with the server's own message.
 */
export function backupErrorKey(error: unknown): BackupErrorKey | null {
  if (!isApiError(error)) return null;
  return backupErrorKeyOfCode(error.code);
}

/** True when the source the call was aimed at no longer exists. */
export function isBackupSourceNotFound(error: unknown): boolean {
  return backupErrorKey(error) === "sourceNotFound";
}
