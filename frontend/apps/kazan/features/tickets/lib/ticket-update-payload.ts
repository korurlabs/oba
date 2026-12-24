import {
  MissionRank,
  type TicketDetailResponse,
  type TicketDrillRequest,
  type TicketDrillResponse,
  type TicketUpdateRequest,
} from "../schemas";
import { toExpirationRequest } from "./ticket-expiration-form";

/**
 * The full update request for a ticket: every field as the detail holds it,
 * with the caller's changes laid over it. The update replaces the whole
 * ticket, so a field the caller does not touch must go back as it was read,
 * or the server would clear it.
 *
 * A key the caller leaves out or sets to `undefined` keeps the detail's value;
 * `null` clears the field. The version is the detail's, so a change saved
 * since the detail was read is refused instead of overwritten.
 *
 * The server refuses a blank description, RCA or lessons learned, so a blank
 * text is sent as null, which removes it.
 */
export function toTicketUpdateRequest(
  detail: TicketDetailResponse,
  changes: Partial<TicketUpdateRequest> = {},
): TicketUpdateRequest {
  const request: TicketUpdateRequest = {
    title: detail.title,
    description: detail.description ?? null,
    type: detail.type,
    status: detail.status,
    priority: detail.priority,
    projectId: detail.project?.id ?? null,
    milestoneId: detail.milestone?.id ?? null,
    controlId: detail.control?.id ?? null,
    vulnerabilityId: detail.vulnerability?.id ?? null,
    playbookId: detail.playbookId ?? null,
    parentTicketId: detail.parentTicketId ?? null,
    percentage: detail.percentage,
    weight: detail.weight ?? null,
    // A ticket from a cache older than the required rank may have none, and
    // the update requires one; the form falls back to the same rank.
    missionRank: detail.missionRank ?? MissionRank.M,
    rca: detail.rca ?? null,
    lessonsLearned: detail.lessonsLearned ?? null,
    dueDate: detail.dueDate ?? null,
    assigneeIds: (detail.assignees ?? []).map((assignee) => assignee.userId),
    reviewerIds: (detail.reviewers ?? []).map((reviewer) => reviewer.userId),
    labelIds: (detail.labels ?? []).map((label) => label.id),
    drill: toDrillRequest(detail.drill),
    expiration: toExpirationRequest(detail.expiration),
    version: detail.version,
  };

  for (const key of Object.keys(changes) as (keyof TicketUpdateRequest)[]) {
    const value = changes[key];
    if (value !== undefined) {
      Object.assign(request, { [key]: value });
    }
  }

  return {
    ...request,
    description: nullWhenBlank(request.description),
    rca: nullWhenBlank(request.rca),
    lessonsLearned: nullWhenBlank(request.lessonsLearned),
  };
}

/** The drill details as an update sends them back; null on a ticket that is not a drill. */
function toDrillRequest(drill: TicketDrillResponse | null | undefined): TicketDrillRequest | null {
  if (!drill) return null;
  return {
    type: drill.type,
    runbookId: drill.runbookId ?? undefined,
    playbookId: drill.playbookId ?? undefined,
    intervalMonths: drill.intervalMonths ?? null,
    hypothesis: drill.hypothesis ?? undefined,
    scope: drill.scope ?? undefined,
    allowedFaults: drill.allowedFaults ?? undefined,
    abortConditions: drill.abortConditions ?? undefined,
    rollback: drill.rollback ?? undefined,
    scenario: drill.scenario ?? undefined,
    successCriteria: drill.successCriteria ?? undefined,
    outcome: drill.outcome ?? undefined,
  };
}

function nullWhenBlank(text: string | null): string | null {
  return text && text.trim() !== "" ? text : null;
}
