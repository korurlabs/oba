import type { useTranslations } from "next-intl";

import type { FileHistoryResponse, ReviewResponse } from "@/features/changes/schemas";
import type { ApiResponse } from "@/types/api";

/** The translator of the `editor.history` messages, the words of the history helpers below. */
export type HistoryTranslator = ReturnType<typeof useTranslations<"editor.history">>;

/** "Version 7, approved, changed": one menu entry's title. */
export function historyEntryTitle(t: HistoryTranslator, entry: FileHistoryResponse): string {
  return t("entryTitle", { number: entry.number, status: entry.status, change: entry.change });
}

/** The entries of every loaded history page, newest first. */
export function historyEntriesOf(
  pages: readonly ApiResponse<FileHistoryResponse[]>[]
): FileHistoryResponse[] {
  return pages.flatMap((page: ApiResponse<FileHistoryResponse[]>) => page.data ?? []);
}

/**
 * The menu's note when it has nothing to choose: no version known yet, or
 * one version only, which holds the file as it is now. Older pages can still
 * hold versions of the file, so the note waits until the last page is loaded.
 */
export function historyEmptyText(
  t: HistoryTranslator,
  entries: readonly FileHistoryResponse[],
  complete: boolean
): string | null {
  if (!complete) return null;
  if (entries.length === 0) return t("noVersion");
  if (entries.length === 1) return t("onlyVersion", { number: entries[0]?.number ?? "" });
  return null;
}

/**
 * What choosing an entry opens: the current version or the viewer's own
 * draft show as the live document, any other version read-only at `at`.
 */
export function historyTarget(entry: FileHistoryResponse): "current" | "draft" | "older" {
  if (entry.current) return "current";
  if (entry.status === "DRAFT") return "draft";
  return "older";
}

/**
 * What the decision time of an entry means: an approval for a version that
 * was approved, and a rejection for a draft a reviewer sent back; null when
 * no one decided yet.
 */
export function decisionText(t: HistoryTranslator, entry: FileHistoryResponse): string | null {
  if (entry.decidedAt == null) return null;
  if (entry.status === "APPROVED" || entry.status === "SUPERSEDED") return t("approved");
  if (entry.status === "DRAFT" || entry.status === "REJECTED") return t("sentBack");
  return null;
}

/** The change that put a file's text in force, with when it was decided and who approved it. */
export type LastChange = {
  entry: FileHistoryResponse;
  decidedAt: string;
  /** The reviewer of the newest approval; null when the version needed none, as a seed. */
  approverId: string | null;
};

/**
 * The newest approved version that changed the file, from history entries
 * newest first. An open or rejected version never changed what repositories
 * receive, so it is passed over; a superseded one still holds the text while
 * no later version changed the file.
 */
export function lastApprovedChange(entries: readonly FileHistoryResponse[]): LastChange | null {
  const entry = entries.find(
    (candidate: FileHistoryResponse) =>
      (candidate.status === "APPROVED" || candidate.status === "SUPERSEDED") &&
      candidate.decidedAt != null
  );
  if (entry === undefined || entry.decidedAt == null) return null;
  const approvals = entry.reviews
    .filter((review: ReviewResponse) => review.decision === "APPROVE")
    .sort((left: ReviewResponse, right: ReviewResponse) =>
      right.createdAt.localeCompare(left.createdAt)
    );
  return { entry, decidedAt: entry.decidedAt, approverId: approvals[0]?.reviewerId ?? null };
}
