"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";
import { Plus } from "lucide-react";

import { Button } from "@oba/ui/sky/button";
import { FilterPopover } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { SearchInput } from "@oba/ui/sky/search-input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { RelativeTime } from "@/components/common";
import { filterLabels, ListPagination } from "@/components/common/list-parts";
import { describeError } from "@/lib/api/error-text";
import { useNow } from "@/lib/use-now";

import { useLessonFilterParams, type LessonFilterParams } from "../hooks/use-lesson-filter-params";
import { useLessonFilters, useLessons } from "../hooks/use-lessons";
import { LESSON_LIMITS, type LessonListResponse } from "../schemas";
import { emptyLessonsText, firstLine, hasActiveFilter, toLessonQuery } from "./lesson-data";
import { NO_LESSON_FILTERS, lessonFilterCategories } from "./lesson-filters";
import { LessonFormDialog } from "./lesson-form-dialog";
import {
  LessonRecordedIn,
  LessonRepository,
  LessonStatusBadge,
  LessonUser,
  ReloadWarning,
} from "./lesson-parts";

export type LessonRowsProps = {
  lessons: readonly LessonListResponse[];
  now: number;
};

/** The lessons as table rows, in the order the API answers: newest first. */
export function LessonRows({ lessons, now }: LessonRowsProps) {
  const t = useTranslations("lessons");
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>{t("fields.title")}</TableHead>
          <TableHead>{t("fields.status")}</TableHead>
          <TableHead>{t("fields.repository")}</TableHead>
          <TableHead>{t("fields.session")}</TableHead>
          <TableHead>{t("fields.user")}</TableHead>
          <TableHead title={t("repeatsHint")}>{t("fields.repeats")}</TableHead>
          <TableHead>{t("fields.created")}</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {lessons.map((lesson: LessonListResponse) => (
          <TableRow key={lesson.id} className="align-top">
            <TableCell className="max-w-md font-medium break-words whitespace-normal">
              <Link href={`/lessons/${encodeURIComponent(lesson.id)}`} className="hover:underline">
                {lesson.title}
              </Link>
              <div className="text-muted-foreground truncate text-xs font-normal">
                {firstLine(lesson.body)}
              </div>
            </TableCell>
            <TableCell>
              <LessonStatusBadge status={lesson.status} />
            </TableCell>
            <TableCell className="whitespace-nowrap">
              <LessonRepository repository={lesson.repository} />
            </TableCell>
            <TableCell>
              <LessonRecordedIn lesson={lesson} className="block max-w-48 truncate" />
            </TableCell>
            <TableCell className="whitespace-nowrap">
              <LessonUser user={lesson.user} />
            </TableCell>
            <TableCell
              className={lesson.recurrences === 0 ? "text-muted-foreground" : "font-medium"}
              title={t("repeatsHint")}
            >
              {lesson.recurrences}
            </TableCell>
            <TableCell className="whitespace-nowrap">
              <RelativeTime value={lesson.createdAt} now={now} />
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}

/** The organization's lessons, newest first: the rules agents read at session start. */
export function LessonsPage() {
  const t = useTranslations("lessons");
  const tList = useTranslations("listParts");
  const tApi = useTranslations("apiErrors");
  const [filters, setFilters] = useLessonFilterParams();
  const lessons = useLessons(toLessonQuery(filters));
  const options = useLessonFilters();
  const now = useNow(60_000);
  const rows = lessons.data?.data ?? [];
  const pagination = lessons.data?.pagination ?? null;

  const onChange = (change: Partial<LessonFilterParams>) => void setFilters({ ...change, page: 1 });
  const newLesson = (
    <LessonFormDialog
      trigger={
        <Button>
          <Plus aria-hidden />
          {t("list.newLesson")}
        </Button>
      }
    />
  );

  return (
    <div className="flex flex-col gap-6">
      <PageHeading title={t("list.title")} description={t("list.description")} />
      <ListToolbar
        search={
          <SearchInput
            value={filters.search}
            onSearchChange={(search: string | undefined) =>
              // The API takes a search of at most this length.
              onChange({ search: search?.slice(0, LESSON_LIMITS.searchMax) ?? null })
            }
            label={t("list.searchLabel")}
            placeholder={t("list.searchPlaceholder")}
            clearLabel={tList("clearSearch")}
          />
        }
        filters={
          <FilterPopover
            categories={lessonFilterCategories(
              t,
              filters,
              onChange,
              options.data?.data ?? undefined
            )}
            onClear={() => onChange({ ...NO_LESSON_FILTERS, search: filters.search })}
            labels={filterLabels(tList)}
          />
        }
        create={newLesson}
      />
      {options.error !== null && (
        <p className="text-warning-text text-sm" role="status">
          {t("list.filterOptionsFailed", { reason: describeError(tApi, options.error) })}
        </p>
      )}
      {lessons.error !== null && lessons.data !== undefined && (
        <ReloadWarning error={lessons.error} />
      )}
      {lessons.error !== null && lessons.data === undefined ? (
        <LoadError
          title={t("list.loadError")}
          message={describeError(tApi, lessons.error)}
          onRetry={() => void lessons.refetch()}
        />
      ) : lessons.data === undefined ? (
        <TableLoading label={t("loading")} />
      ) : rows.length === 0 ? (
        <ListEmptyState
          filtered={hasActiveFilter(filters) || filters.page > 1}
          onClearFilters={() => onChange(NO_LESSON_FILTERS)}
          create={newLesson}
          labels={{
            emptyTitle: t("list.emptyTitle"),
            emptyDescription: emptyLessonsText(t, filters),
            filteredTitle: t("list.filteredTitle"),
            filteredDescription: emptyLessonsText(t, filters),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <LessonRows lessons={rows} now={now} />
      )}
      <ListPagination
        pagination={pagination}
        noun="lessons"
        onPageChange={(page: number) => void setFilters({ page })}
      />
    </div>
  );
}
