import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { RepositoryLink, SessionLink, UserLink } from "@/components/common";
import { describeError } from "@/lib/api/error-text";

import type { LessonListResponse, LessonReferenceResponse, LessonStatus } from "../schemas";
import { LESSON_STATUS_VARIANTS, recordedIn } from "./lesson-data";

export function LessonStatusBadge({ status }: { status: LessonStatus }) {
  const t = useTranslations("lessons");
  return <Badge variant={LESSON_STATUS_VARIANTS[status]}>{t(`status.${status}`)}</Badge>;
}

/**
 * The repository a lesson belongs to, linked to its page. A lesson of no
 * repository applies to every repository, which the hover title says.
 */
export function LessonRepository({
  repository,
  className,
}: {
  repository: LessonReferenceResponse | null | undefined;
  className?: string;
}) {
  const t = useTranslations("lessons");
  if (!repository) {
    return (
      <span className={className} title={t("organizationWideHint")}>
        {t("organizationWide")}
      </span>
    );
  }
  return (
    <RepositoryLink repositoryId={repository.id} name={repository.name} className={className} />
  );
}

/**
 * A user of a lesson, the author, decider or evidence sender, linked to their
 * sessions, or an agent to its runs; one who left reads as a former member.
 */
export function LessonUser({
  user,
  className,
}: {
  user: LessonReferenceResponse;
  className?: string;
}) {
  const t = useTranslations("lessons");
  return (
    <UserLink
      userId={user.id}
      name={user.name?.trim() || t("formerMember")}
      agent={user.userKind === "AGENT"}
      className={className}
    />
  );
}

/**
 * The session that recorded a lesson, linked to its page, or a muted word
 * that says why there is no link, with the reason on hover.
 */
export function LessonRecordedIn({
  lesson,
  className,
}: {
  lesson: Pick<LessonListResponse, "claudeSessionId" | "session">;
  className?: string;
}) {
  const t = useTranslations("lessons");
  const where = recordedIn(lesson);
  if (where.kind === "session") {
    return (
      <SessionLink
        sessionId={where.session.sessionId}
        title={where.session.title}
        startedAt={null}
        className={className}
      />
    );
  }
  const [text, hint] =
    where.kind === "unknownSession"
      ? [t("unknownSession"), t("unknownSessionHint")]
      : [t("noSession"), t("noSessionHint")];
  return (
    <span className="text-muted-foreground" title={hint}>
      {text}
    </span>
  );
}

/** Says that a reload failed, so rows kept on screen are not taken for the current answer. */
export function ReloadWarning({ error }: { error: unknown }) {
  const t = useTranslations("lessons");
  const tApi = useTranslations("apiErrors");
  return (
    <p className="text-warning-text text-sm" role="status">
      {t("reloadFailed", { reason: describeError(tApi, error) })}
    </p>
  );
}
