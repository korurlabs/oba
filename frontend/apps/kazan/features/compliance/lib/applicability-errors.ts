import { isApiError } from "@oba/shared/api/axios";
import { APPLICABILITY_ERROR_CODES } from "../schemas";

type ApplicabilityErrorKey = keyof typeof APPLICABILITY_ERROR_CODES;

const KEY_BY_CODE: ReadonlyMap<string, ApplicabilityErrorKey> = new Map(
  (Object.entries(APPLICABILITY_ERROR_CODES) as [ApplicabilityErrorKey, string][]).map(
    ([key, code]) => [code, key]
  )
);

/**
 * The `compliance.soa.errors` key of a refused applicability write, or null
 * for any other failure, which the caller reports with the server's message.
 */
export function applicabilityErrorKey(error: unknown): ApplicabilityErrorKey | null {
  if (!isApiError(error) || !error.code) return null;
  return KEY_BY_CODE.get(error.code) ?? null;
}
