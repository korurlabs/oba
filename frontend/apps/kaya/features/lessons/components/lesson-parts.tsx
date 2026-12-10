import Link from "next/link";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { describeError } from "@/lib/api/error-text";

import type { LessonSessionResponse, LessonStatus } from "../schemas";
import { LESSON_STATUS_VARIANTS, sessionText } from "./lesson-data";

export function LessonStatusBadge({ status }: { status: LessonStatus }) {
  const t = useTranslations("lessons");
  return <Badge variant={LESSON_STATUS_VARIANTS[status]}>{t(`status.${status}`)}</Badge>;
}

/** A link to the session that recorded a lesson; the session page takes the Claude Code id. */
export function LessonSessionLink({ session }: { session: LessonSessionResponse }) {
  const text = sessionText(session);
  return (
    <Link
      href={`/sessions/${encodeURIComponent(session.sessionId)}`}
      title={text}
      className="block max-w-48 truncate hover:underline"
    >
      {text}
    </Link>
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
