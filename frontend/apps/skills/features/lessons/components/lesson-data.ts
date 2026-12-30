import type { RepositoryResponse } from "@/features/sessions/schemas";

import { ORGANIZATION_WIDE, type LessonFilterParams } from "../hooks/use-lesson-filter-params";
import { LESSONS_PAGE_SIZE } from "../hooks/use-lessons";
import type {
  LessonDecision,
  LessonListResponse,
  LessonQueryRequest,
  LessonReferenceResponse,
  LessonSessionResponse,
  LessonStatus,
  LessonsTranslator,
} from "../schemas";

type BadgeVariant = "muted" | "warning" | "success" | "error" | "info" | "secondary";

/** Each status's badge color; its label is the `lessons.status` message, which the filter offers too. */
export const LESSON_STATUS_VARIANTS: Readonly<Record<LessonStatus, BadgeVariant>> = {
  PROPOSED: "warning",
  APPROVED: "success",
  REJECTED: "error",
  RETIRED: "secondary",
};

/**
 * The decisions the server takes from each status: a proposed lesson is
 * approved or rejected, an approved one is retired or approved again, which
 * starts its recurrence count over. Rejected and retired lessons are final.
 */
export function decisionChoices(status: LessonStatus): readonly LessonDecision[] {
  if (status === "PROPOSED") return ["APPROVE", "REJECT"];
  if (status === "APPROVED") return ["APPROVE", "RETIRE"];
  return [];
}

/** The URL filters as the list request; an unknown page falls back to the first. */
export function toLessonQuery(filters: LessonFilterParams): LessonQueryRequest {
  const query: LessonQueryRequest = {
    page: Math.max(1, filters.page),
    amount: LESSONS_PAGE_SIZE,
  };
  if (filters.repositoryId === ORGANIZATION_WIDE) query.organizationWide = true;
  else if (filters.repositoryId !== null && filters.repositoryId !== "")
    query.repositoryId = filters.repositoryId;
  if (filters.userId !== null && filters.userId !== "") query.userId = filters.userId;
  if (filters.status !== null) query.status = filters.status;
  const search = filters.search?.trim() ?? "";
  if (search !== "") query.search = search;
  return query;
}

/** Whether a filter narrows the list. */
export function hasActiveFilter(filters: LessonFilterParams): boolean {
  return (
    filters.status !== null ||
    filters.repositoryId !== null ||
    filters.userId !== null ||
    filters.search !== null
  );
}

/** The text of an empty list; a page past the last can be empty after another member's delete. */
export function emptyLessonsText(t: LessonsTranslator, filters: LessonFilterParams): string {
  if (hasActiveFilter(filters)) return t("list.noMatch");
  if (filters.page > 1) return t("list.emptyPage");
  return t("list.noneYet");
}

/**
 * A reference's name, or the fallback word when the API no longer knows it,
 * such as a user who left the organization. An id fragment means nothing to a
 * reader, so it is never shown.
 */
export function referenceName(reference: LessonReferenceResponse, fallback: string): string {
  return reference.name?.trim() || fallback;
}

/** The repository column's text: a lesson without a repository applies to every repository. */
export function repositoryText(
  t: LessonsTranslator,
  repository: LessonReferenceResponse | null | undefined
): string {
  return repository ? referenceName(repository, t("deletedRepository")) : t("organizationWide");
}

/** A markdown line marker at the start of a line: a heading, a list bullet or number, or a quote. */
const LINE_MARKER = /^(?:#{1,6}\s+|[-*+]\s+|\d+[.)]\s+|>\s*)+/;

/**
 * The first line of a lesson's text that holds anything, which the list shows
 * under the title. The body is markdown, so a heading or bullet marker is
 * dropped: "## Why" reads as "Why".
 */
export function firstLine(body: string): string {
  for (const line of body.split("\n")) {
    const text = line.trim().replace(LINE_MARKER, "").trim();
    if (text !== "") return text;
  }
  return "";
}

/**
 * Where a lesson was recorded, as far as the viewer may know. The API leaves
 * out the session id when no session recorded the lesson and also when the
 * session is not the viewer's to read, so those two cases cannot be told apart
 * and share one word. A session id without a session is one Skills never
 * recorded, such as one on a machine that does not report to Skills.
 */
export type RecordedIn =
  | { kind: "session"; session: LessonSessionResponse }
  | { kind: "unknownSession" }
  | { kind: "none" };

export function recordedIn(
  lesson: Pick<LessonListResponse, "claudeSessionId" | "session">
): RecordedIn {
  if (lesson.session) return { kind: "session", session: lesson.session };
  if (lesson.claudeSessionId) return { kind: "unknownSession" };
  return { kind: "none" };
}

/**
 * The repositories a lesson can move to. The server refuses a move to an
 * archived repository, so those are left out, except the one the lesson already
 * has: an edit that keeps it stays allowed, and a list that has not loaded yet
 * must not drop it.
 */
export function repositoryChoices(
  repositories: readonly RepositoryResponse[],
  current: LessonReferenceResponse | null | undefined,
  deletedName: string
): { id: string; name: string }[] {
  const choices = repositories
    .filter(
      (repository: RepositoryResponse) =>
        repository.status === "ACTIVE" || repository.id === current?.id
    )
    .map(({ id, name }: RepositoryResponse) => ({ id, name }));
  if (current && !choices.some((choice) => choice.id === current.id)) {
    choices.push({ id: current.id, name: referenceName(current, deletedName) });
  }
  return choices.sort((left, right) => left.name.localeCompare(right.name));
}
