import { describeError } from "@/lib/api/error-text";
import { KayaApiError } from "@/lib/api/errors";
import { dateTimeText } from "@/lib/format-time";

import type {
  PlanDetailResponse,
  PlanFeedbackDecision,
  PlanFeedbackResponse,
  PlanHandoffResponse,
  PlanKind,
  PlanVersionSource,
  PlanVersionSummaryResponse,
} from "../schemas";
import type { PlansTranslator } from "./plan-data";

export const DECISION_LABELS: Readonly<Record<PlanFeedbackDecision, string>> = {
  APPROVE: "Approved",
  REQUEST_CHANGES: "Requested changes",
  COMMENT: "Commented",
};

export const DECISION_BUTTONS: Readonly<Record<PlanFeedbackDecision, string>> = {
  APPROVE: "Approve",
  REQUEST_CHANGES: "Request changes",
  COMMENT: "Comment",
};

export const SOURCE_LABELS: Readonly<Record<PlanVersionSource, string>> = {
  FILE: "File",
  PLAN_MODE: "Plan mode",
  MESSAGE: "Message",
  AGENT_RUN: "Agent run",
};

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

/** A version as the select lists it: number, source, session and time. */
export function versionLabel(version: PlanVersionSummaryResponse): string {
  return [
    `Version ${version.number}`,
    SOURCE_LABELS[version.source],
    versionOrigin(version),
    dateTimeText(version.capturedAt),
  ].join(" · ");
}

/** The session that captured a version; an agent run's version has none. */
function versionOrigin(version: PlanVersionSummaryResponse): string {
  if (version.sessionId) return `session ${version.sessionId.slice(0, 8)}`;
  return version.source === "AGENT_RUN" ? "no session" : "session deleted";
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
  plan: Pick<PlanDetailResponse, "kind" | "reviewState" | "canApprove">
): string | null {
  if (plan.kind !== "AGENT" || plan.canApprove) return null;
  if (plan.reviewState !== "OPEN") {
    return "The latest version is decided and its agent run is queued. A new version opens for review when the agent plans again.";
  }
  return "Only an admin or owner of the organization, other than the plan's agent, approves an agent plan or requests changes. You can comment.";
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
 * reads as every other form in Kaya reads it.
 */
export function planRefusalText(error: unknown, action: FeedbackAction, kind: PlanKind): string {
  if (error instanceof KayaApiError) {
    switch (error.code) {
      case "KAY_PLN_001":
        return "A newer version of this plan exists. On an older version you can only comment; open the latest version to approve or request changes.";
      case "KAY_PLN_002":
        return "Kaya refused the comment or the line range: a decision other than Approve needs a comment, and the lines must lie within this version.";
      case "KAY_PLN_003":
        return "This feedback has already reached a session, so it can no longer be withdrawn.";
      case "KAY_PLN_005":
        return "This agent plan is already approved or sent back, and its run is queued. A new version opens for review when the agent plans again.";
      case "KAY_PLN_006":
        return "This decision queued an agent run, so it can no longer be withdrawn.";
      case "GEN_SEC_003":
        if (action === "withdraw") return "You can withdraw only your own feedback.";
        return kind === "AGENT"
          ? "Only an admin or owner of the organization, other than the plan's agent, can approve an agent plan or request changes."
          : "Only the user who wrote the plan, an admin or an owner can approve it.";
    }
  }
  return describeError(error);
}
