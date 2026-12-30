import { describeError, type ApiErrorTranslator } from "@/lib/api/error-text";
import { SkillsApiError } from "@/lib/api/errors";
import { dateTimeText, type TimeTranslator } from "@/lib/format-time";

import type {
  PlanDetailResponse,
  PlanFeedbackDecision,
  PlanFeedbackResponse,
  PlanHandoffResponse,
  PlanKind,
  PlanSessionResponse,
  PlanVersionSummaryResponse,
} from "../schemas";
import type { PlansTranslator } from "./plan-data";

/**
 * The decisions the form offers. An older version takes only a comment, since
 * the server refuses a decision there; Approve is left out for a member who
 * is neither the plan's user nor an admin or owner. On an agent plan both
 * decisions queue an agent run, so only a reader who may approve gets either.
 */
export function feedbackDecisions(
  kind: PlanKind,
  canApprove: boolean,
  isLatestVersion: boolean
): PlanFeedbackDecision[] {
  if (!isLatestVersion) return ["COMMENT"];
  if (canApprove) return ["REQUEST_CHANGES", "COMMENT", "APPROVE"];
  return kind === "AGENT" ? ["COMMENT"] : ["REQUEST_CHANGES", "COMMENT"];
}

/**
 * How a session the plan names reads: the latest version's session by its
 * title, any other as "another session". The plan names other sessions only
 * by their Claude Code id, which means nothing to a reader.
 */
export function sessionTitleOf(
  t: PlansTranslator,
  sessionId: string,
  latestSession: PlanSessionResponse | null | undefined
): string {
  if (latestSession?.sessionId === sessionId) {
    return latestSession.title?.trim() || t("detail.latestSessionUntitled");
  }
  return t("detail.anotherSession");
}

/** A version as the select lists it: number, source, session and time. */
export function versionLabel(
  t: PlansTranslator,
  tTime: TimeTranslator,
  version: PlanVersionSummaryResponse,
  latestSession: PlanSessionResponse | null | undefined = null
): string {
  return [
    t("detail.versionNumber", { number: version.number }),
    t(`detail.source.${version.source}`),
    versionOrigin(t, version, latestSession),
    dateTimeText(tTime, version.capturedAt),
  ].join(" · ");
}

/** The session that captured a version; an agent run's version has none. */
function versionOrigin(
  t: PlansTranslator,
  version: PlanVersionSummaryResponse,
  latestSession: PlanSessionResponse | null | undefined
): string {
  if (version.sessionId) {
    return t("detail.versionSession", {
      session: sessionTitleOf(t, version.sessionId, latestSession),
    });
  }
  return t(
    version.source === "AGENT_RUN" ? "detail.versionNoSession" : "detail.versionSessionDeleted"
  );
}

/**
 * Only the reviewer withdraws feedback, and only while no session has
 * received it. A decision on an agent plan has queued its run, so it stays.
 */
export function mayWithdraw(
  feedback: PlanFeedbackResponse,
  userId: string,
  kind: PlanKind
): boolean {
  if (kind === "AGENT" && feedback.decision !== "COMMENT") return false;
  return feedback.reviewer.id === userId && feedback.deliveredAt == null;
}

/**
 * Why the form offers no decision on an agent plan, or null when it offers
 * one or the plan is of another kind. A decision queues an agent run, so an
 * agent plan is decided once per version, by an admin or owner only.
 */
export function agentDecisionNote(
  t: PlansTranslator,
  plan: Pick<PlanDetailResponse, "kind" | "reviewState" | "canApprove">
): string | null {
  if (plan.kind !== "AGENT" || plan.canApprove) return null;
  if (plan.reviewState !== "OPEN") return t("detail.agentDecided");
  return t("detail.agentApproverOnly");
}

/** The status of a unit: that of the first feature handoff that implements it, if any. */
export function unitStatus(
  t: PlansTranslator,
  handoffs: readonly PlanHandoffResponse[],
  unitNumber: number | null
): { handoff: PlanHandoffResponse | null; text: string } {
  const handoff =
    unitNumber === null
      ? undefined
      : handoffs.find((candidate: PlanHandoffResponse) => candidate.unitNumber === unitNumber);
  if (handoff === undefined) return { handoff: null, text: t("outline.noHandoffYet") };
  return { handoff, text: handoff.status ?? t("outline.noStatusLine") };
}

export type FeedbackAction = "feedback" | "withdraw";

/**
 * Plain words for a refused feedback or withdrawal. The plan codes are this
 * feature's own; a role refusal is told by what was tried; anything else
 * reads as every other form in Skills reads it.
 */
export function planRefusalText(
  t: PlansTranslator,
  tApi: ApiErrorTranslator,
  error: unknown,
  action: FeedbackAction,
  kind: PlanKind
): string {
  if (error instanceof SkillsApiError) {
    switch (error.code) {
      case "SKL_PLN_001":
        return t("refusal.staleVersion");
      case "SKL_PLN_002":
        return t("refusal.badCommentOrRange");
      case "SKL_PLN_003":
        return t("refusal.alreadyDelivered");
      case "SKL_PLN_005":
        return t("refusal.agentDecided");
      case "SKL_PLN_006":
        return t("refusal.decisionQueuedRun");
      case "GEN_SEC_003":
        if (action === "withdraw") return t("refusal.withdrawOwnOnly");
        return t(kind === "AGENT" ? "refusal.agentApproverOnly" : "refusal.approverOnly");
    }
  }
  return describeError(tApi, error);
}
