import { isApiError } from "@oba/shared/api/axios";
import { MAX_MAIL_BYTES, sizeRefusalSchema } from "../schemas";

const MEGABYTE = 1024 * 1024;

/** The most megabytes the server takes, as a refusal names it; else the most of one mail. */
export function limitOf(error: unknown): number {
  const values = sizeRefusalSchema.safeParse(isApiError(error) ? error.errorValues : null);
  const bytes = values.success ? values.data.limitBytes : MAX_MAIL_BYTES;
  // Rounded down, so the page never promises more than the server takes.
  return Math.floor((bytes / MEGABYTE) * 10) / 10;
}
