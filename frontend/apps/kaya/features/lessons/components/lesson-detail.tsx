"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";
import { ArrowLeft, ExternalLink, Pencil, Trash2 } from "lucide-react";

import { Button } from "@oba/ui/sky/button";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { showHiddenCharacters } from "@/components/common/markdown-blocks";
import { ConfirmDialog } from "@/components/ui/confirm-dialog";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { safeHttpsUrl } from "@/features/agent-runs/lib/agent-run-state";
import { describeError } from "@/lib/api/error-text";
import { ERROR_CODES, KayaApiError } from "@/lib/api/errors";
import { dateTimeText } from "@/lib/format-time";

import { useDeleteLesson, useLesson } from "../hooks/use-lessons";
import type { LessonDetailResponse, LessonEvidenceResponse } from "../schemas";
import { referenceName, repositoryText } from "./lesson-data";
import { LessonDecisionButtons } from "./lesson-decision-dialog";
import { LessonFormDialog } from "./lesson-form-dialog";
import { LessonSessionLink, LessonStatusBadge, ReloadWarning } from "./lesson-parts";

function Meta({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex min-w-0 flex-col gap-0.5">
      <dt className="text-muted-foreground text-xs">{label}</dt>
      <dd className="text-sm break-words">{children}</dd>
    </div>
  );
}

function BackLink() {
  const t = useTranslations("lessons");
  return (
    <Link
      href="/lessons"
      className="text-muted-foreground hover:text-foreground flex w-fit items-center gap-1 text-sm"
    >
      <ArrowLeft className="size-4" aria-hidden />
      {t("detail.allLessons")}
    </Link>
  );
}

/** Deletes the lesson for good, then leaves its page, which would otherwise read a 404. */
function DeleteLesson({ lessonId }: { lessonId: string }) {
  const t = useTranslations("lessons");
  const router = useRouter();
  const remove = useDeleteLesson();
  return (
    <ConfirmDialog
      trigger={
        <Button variant="outline" size="sm">
          <Trash2 aria-hidden />
          {t("detail.delete")}
        </Button>
      }
      title={t("detail.deleteTitle")}
      description={t("detail.deleteDescription")}
      confirmLabel={t("detail.delete")}
      destructive
      onConfirm={async () => {
        await remove.mutateAsync(lessonId);
        router.push("/lessons");
      }}
    />
  );
}

/**
 * The links and excerpts that back the lesson, newest first. Agents and
 * members write them, so the excerpt stays plain text and only an https URL
 * becomes a link.
 */
function Evidence({ evidence }: { evidence: readonly LessonEvidenceResponse[] }) {
  const t = useTranslations("lessons");
  const tTime = useTranslations("time");
  if (evidence.length === 0) {
    return <p className="text-muted-foreground text-sm">{t("detail.noEvidence")}</p>;
  }
  return (
    <ol className="flex flex-col gap-3">
      {evidence.map((item: LessonEvidenceResponse) => {
        const url = safeHttpsUrl(item.url);
        return (
          <li key={item.id} className="flex flex-col gap-1 rounded-md border p-3">
            <div className="flex flex-wrap items-center gap-2 text-sm">
              <span className="font-medium">{t(`evidenceKind.${item.kind}`)}</span>
              <span>{t(`evidenceSource.${item.source}`)}</span>
              <span className="text-muted-foreground">{referenceName(item.user)}</span>
              <span className="text-muted-foreground text-xs">
                {dateTimeText(tTime, item.createdAt)}
              </span>
            </div>
            {url !== null ? (
              <a
                href={url}
                target="_blank"
                rel="noopener noreferrer"
                className="text-primary inline-flex w-fit items-center gap-1 text-xs font-medium break-all hover:underline"
              >
                {url}
                <ExternalLink className="size-3 shrink-0" aria-hidden />
              </a>
            ) : (
              <span className="text-muted-foreground text-xs break-all">{item.url}</span>
            )}
            <p className="text-sm break-words whitespace-pre-wrap">
              {showHiddenCharacters(item.excerpt)}
            </p>
          </li>
        );
      })}
    </ol>
  );
}

function LessonView({ lesson }: { lesson: LessonDetailResponse }) {
  const t = useTranslations("lessons");
  const tTime = useTranslations("time");
  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={lesson.title}
        back={{ href: "/lessons", label: t("detail.allLessons") }}
        actions={
          (lesson.canDecide || lesson.canEdit) && (
            <>
              {lesson.canDecide && (
                <LessonDecisionButtons lessonId={lesson.id} status={lesson.status} />
              )}
              {lesson.canEdit && (
                <>
                  <LessonFormDialog
                    lesson={lesson}
                    trigger={
                      <Button variant="outline" size="sm">
                        <Pencil aria-hidden />
                        {t("detail.edit")}
                      </Button>
                    }
                  />
                  <DeleteLesson lessonId={lesson.id} />
                </>
              )}
            </>
          )
        }
        description={
          <dl className="mt-2 grid grid-cols-2 gap-x-6 gap-y-2 sm:grid-cols-3 lg:grid-cols-5">
            <Meta label={t("fields.status")}>
              <LessonStatusBadge status={lesson.status} />
            </Meta>
            <Meta label={t("fields.repository")}>{repositoryText(t, lesson.repository)}</Meta>
            {lesson.session && (
              <Meta label={t("fields.session")}>
                <LessonSessionLink session={lesson.session} />
              </Meta>
            )}
            <Meta label={t("fields.user")}>{referenceName(lesson.user)}</Meta>
            <Meta label={t("fields.created")}>{dateTimeText(tTime, lesson.createdAt)}</Meta>
            <Meta label={t("fields.updated")}>{dateTimeText(tTime, lesson.updatedAt)}</Meta>
            {lesson.decidedAt && (
              <Meta label={t("fields.decided")}>
                {lesson.decidedBy ? `${referenceName(lesson.decidedBy)}, ` : ""}
                {dateTimeText(tTime, lesson.decidedAt)}
              </Meta>
            )}
            <Meta label={t("fields.recurrences")}>{lesson.recurrences}</Meta>
          </dl>
        }
      />
      {lesson.decisionReason && (
        <section className="flex flex-col gap-1" aria-labelledby="decision-reason-title">
          <h2 id="decision-reason-title">{t("detail.decisionReason")}</h2>
          <p className="text-sm break-words whitespace-pre-wrap">{lesson.decisionReason}</p>
        </section>
      )}
      {/* Raw text, not markdown: sessions receive the body as it is, so the
          approver must see every character the session will read, invisible ones as markers. */}
      <pre className="bg-muted rounded-md p-3 font-mono text-sm break-words whitespace-pre-wrap">
        {showHiddenCharacters(lesson.body)}
      </pre>
      <section className="flex flex-col gap-3" aria-labelledby="evidence-title">
        <h2 id="evidence-title">{t("detail.evidence")}</h2>
        <Evidence evidence={lesson.evidence} />
      </section>
    </div>
  );
}

/**
 * One lesson with its text exactly as sessions receive it, its status, last
 * decision and evidence. Edit and Delete show only with `canEdit`, the
 * decisions only with `canDecide`; the server still refuses anyone else.
 */
export function LessonDetail({ lessonId }: { lessonId: string }) {
  const t = useTranslations("lessons");
  const tApi = useTranslations("apiErrors");
  const lesson = useLesson(lessonId);
  const detail = lesson.data?.data;
  if (lesson.error !== null && detail === undefined) {
    const gone =
      lesson.error instanceof KayaApiError && lesson.error.code === ERROR_CODES.NOT_FOUND;
    return (
      <div className="flex flex-col gap-4">
        <BackLink />
        <LoadError
          title={gone ? t("detail.notFound") : t("detail.loadError")}
          message={describeError(tApi, lesson.error)}
          onRetry={() => void lesson.refetch()}
        />
      </div>
    );
  }
  if (!detail) return <TableLoading label={t("detail.loading")} />;
  return (
    <div className="flex flex-col gap-3">
      {lesson.error !== null && <ReloadWarning error={lesson.error} />}
      <LessonView lesson={detail} />
    </div>
  );
}
