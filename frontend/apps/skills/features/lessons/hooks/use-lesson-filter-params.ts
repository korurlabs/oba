"use client";

import { parseAsInteger, parseAsString, parseAsStringEnum, useQueryStates } from "nuqs";
import type { Values } from "nuqs";

import { LessonStatusSchema } from "../schemas";

/** The repository filter's value for lessons of no repository; the API takes it as `organizationWide`. */
export const ORGANIZATION_WIDE = "ORGANIZATION_WIDE";

/**
 * The lesson list's filters, kept in the URL so a filtered list can be reloaded
 * and shared; no status shows every lesson.
 */
export const lessonFilterParams = {
  search: parseAsString,
  status: parseAsStringEnum(LessonStatusSchema.options),
  repositoryId: parseAsString,
  userId: parseAsString,
  page: parseAsInteger.withDefault(1),
};

export type LessonFilterParams = Values<typeof lessonFilterParams>;

export function useLessonFilterParams() {
  return useQueryStates(lessonFilterParams);
}
