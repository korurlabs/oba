"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { describeError } from "@/lib/api/error-text";
import { dateTimeText } from "@/lib/format-time";

import { useLessons } from "../hooks/use-lessons";
import { LESSON_LIMITS, type LessonListResponse } from "../schemas";
import { repositoryText } from "./lesson-data";
import { LessonStatusBadge, ReloadWarning } from "./lesson-parts";

/** The lessons a session recorded, newest first, each linking to its page. */
export function SessionLessonsPanel({ sessionId }: { sessionId: string }) {
  const t = useTranslations("lessons");
  const tApi = useTranslations("apiErrors");
  const tTime = useTranslations("time");
  const lessons = useLessons({ sessionId, page: 1, amount: LESSON_LIMITS.pageSizeMax });
  const rows = lessons.data?.data;
  if (lessons.error !== null && rows == null) {
    return (
      <p className="text-error text-sm" role="alert">
        {t("sessionLoadFailed", { reason: describeError(tApi, lessons.error) })}
      </p>
    );
  }
  if (rows == null) {
    return <p className="text-muted-foreground text-sm">{t("loading")}</p>;
  }
  if (rows.length === 0) {
    return <p className="text-muted-foreground text-sm">{t("sessionNone")}</p>;
  }
  return (
    <div className="flex flex-col gap-2">
      {lessons.error !== null && <ReloadWarning error={lessons.error} />}
      <ul className="flex flex-col divide-y rounded-md border">
        {rows.map((lesson: LessonListResponse) => (
          <li key={lesson.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-3 py-2">
            <Link
              href={`/lessons/${encodeURIComponent(lesson.id)}`}
              className="min-w-0 flex-1 font-medium break-words hover:underline"
            >
              {lesson.title}
            </Link>
            <LessonStatusBadge status={lesson.status} />
            <span className="text-muted-foreground text-xs">
              {repositoryText(t, lesson.repository)}
            </span>
            <span className="text-muted-foreground text-xs">
              {dateTimeText(tTime, lesson.createdAt)}
            </span>
          </li>
        ))}
      </ul>
    </div>
  );
}
