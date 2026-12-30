import type { FilterCategory, FilterOption } from "@oba/ui/sky/filter-popover";

import { withChosen } from "@/components/common/list-parts";

import { ORGANIZATION_WIDE, type LessonFilterParams } from "../hooks/use-lesson-filter-params";
import {
  LessonStatusSchema,
  type LessonFiltersResponse,
  type LessonReferenceResponse,
  type LessonStatus,
  type LessonsTranslator,
} from "../schemas";
import { referenceName } from "./lesson-data";

/** Every filter of the lesson list cleared, the search included. */
export const NO_LESSON_FILTERS: Partial<LessonFilterParams> = {
  search: null,
  status: null,
  repositoryId: null,
  userId: null,
};

function referenceOptions(
  references: readonly LessonReferenceResponse[] | undefined,
  fallback: string
): FilterOption[] {
  return (references ?? []).map((reference: LessonReferenceResponse) => ({
    value: reference.id,
    label: referenceName(reference, fallback),
  }));
}

/**
 * The lesson list's filter categories: the status, with "Awaiting approval"
 * for the lessons that wait for a decision, the repositories and authors that
 * hold lessons, and "Organization-wide" for the lessons of no repository.
 */
export function lessonFilterCategories(
  t: LessonsTranslator,
  filters: LessonFilterParams,
  onChange: (change: Partial<LessonFilterParams>) => void,
  options: LessonFiltersResponse | undefined
): FilterCategory[] {
  return [
    {
      key: "status",
      label: t("fields.status"),
      mode: "single",
      options: LessonStatusSchema.options.map((status: LessonStatus) => ({
        value: status,
        label: t(`status.${status}`),
      })),
      value: filters.status,
      onChange: (value: string | null) =>
        onChange({ status: value === null ? null : LessonStatusSchema.parse(value) }),
    },
    {
      key: "repositoryId",
      label: t("fields.repository"),
      mode: "single",
      searchable: true,
      options: withChosen(
        [
          { value: ORGANIZATION_WIDE, label: t("organizationWide") },
          ...referenceOptions(options?.repositories, t("deletedRepository")),
        ],
        filters.repositoryId
      ),
      value: filters.repositoryId,
      onChange: (repositoryId: string | null) => onChange({ repositoryId }),
    },
    {
      key: "userId",
      label: t("fields.user"),
      mode: "single",
      searchable: true,
      options: withChosen(referenceOptions(options?.users, t("formerMember")), filters.userId),
      value: filters.userId,
      onChange: (userId: string | null) => onChange({ userId }),
    },
  ];
}
