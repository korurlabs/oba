import { isApiError } from "@oba/shared/api/axios";
import { CONTROL_ERROR_CODES } from "../schemas";

type ControlErrorKey = keyof typeof CONTROL_ERROR_CODES;

const KEY_BY_CODE: ReadonlyMap<string, ControlErrorKey> = new Map(
  (Object.entries(CONTROL_ERROR_CODES) as [ControlErrorKey, string][]).map(([key, code]) => [
    code,
    key,
  ])
);

/**
 * The `compliance.errors` key of a refused control write, or null for any other
 * failure, which the caller reports with the server's own message.
 */
export function controlErrorKey(error: unknown): ControlErrorKey | null {
  if (!isApiError(error) || !error.code) return null;
  return KEY_BY_CODE.get(error.code) ?? null;
}

/** True when the control the write was aimed at no longer exists. */
export function isControlNotFound(error: unknown): boolean {
  return isApiError(error, CONTROL_ERROR_CODES.notFound);
}

/**
 * True when someone changed the control after the copy the write was based
 * on was read; the server wrote nothing and the user has to reload.
 */
export function isControlStale(error: unknown): boolean {
  return isApiError(error, CONTROL_ERROR_CODES.stale);
}
