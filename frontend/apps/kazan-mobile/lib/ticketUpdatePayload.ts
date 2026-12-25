import type { TicketDetail, TicketDrill } from "@/lib/schemas/tickets";

/**
 * `TicketDrillRequest`: the drill details of a DRILL ticket, sent whole on
 * every update of one, since a field left out is cleared.
 */
export interface TicketDrillRequest {
  type: string;
  runbookId: string | null;
  playbookId: string | null;
  intervalMonths: number | null;
  hypothesis: string | null;
  scope: string | null;
  allowedFaults: string | null;
  abortConditions: string | null;
  rollback: string | null;
  scenario: string | null;
  successCriteria: string | null;
  outcome: string | null;
}

/**
 * `TicketUpdateRequest`, the body of `PUT .../tickets/{ticketId}`: the whole
 * ticket as it should be stored. A null optional field clears it and an
 * empty list removes every entry, so the fields the user did not change are
 * sent back as they were read. `version` is the one read; the API refuses
 * the write with 409 when the ticket changed since.
 */
export interface TicketUpdateRequest {
  title: string;
  /** Markdown; null removes it, since the API refuses a blank text. */
  description: string | null;
  type: string;
  status: string;
  priority: string | null;
  projectId: string | null;
  milestoneId: string | null;
  controlId: string | null;
  vulnerabilityId: string | null;
  /** Only an INCIDENT ticket takes a playbook. */
  playbookId: string | null;
  parentTicketId: string | null;
  /** Required, a whole number from 0 to 100; the API refuses a missing value with 422. */
  percentage: number;
  weight: number | null;
  missionRank: string | null;
  rca: string | null;
  lessonsLearned: string | null;
  /** An instant with `Z`; null removes it. */
  dueDate: string | null;
  assigneeIds: string[];
  reviewerIds: string[];
  labelIds: string[];
  /** Required for a DRILL ticket and refused on any other type. */
  drill: TicketDrillRequest | null;
  version: number;
}

/** The fields a write changes; every other field keeps the value read. */
export type TicketUpdateChanges = Partial<Omit<TicketUpdateRequest, "version">>;

/** The API refuses a blank text, so a text emptied by the user is sent as null, which removes it. */
function textOrNull(text: string | null | undefined): string | null {
  return text && text.trim() !== "" ? text : null;
}

function drillRequestOf(drill: TicketDrill | null | undefined): TicketDrillRequest | null {
  if (!drill) return null;
  return {
    type: drill.type,
    runbookId: drill.runbookId ?? null,
    playbookId: drill.playbookId ?? null,
    intervalMonths: drill.intervalMonths ?? null,
    hypothesis: drill.hypothesis ?? null,
    scope: drill.scope ?? null,
    allowedFaults: drill.allowedFaults ?? null,
    abortConditions: drill.abortConditions ?? null,
    rollback: drill.rollback ?? null,
    scenario: drill.scenario ?? null,
    successCriteria: drill.successCriteria ?? null,
    outcome: drill.outcome ?? null,
  };
}

/** The full update of a ticket as the detail holds it, with no change. */
function requestOf(detail: TicketDetail): TicketUpdateRequest {
  return {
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
    missionRank: detail.missionRank,
    rca: detail.rca ?? null,
    lessonsLearned: detail.lessonsLearned ?? null,
    dueDate: detail.dueDate,
    assigneeIds: (detail.assignees ?? []).map((person) => person.userId),
    reviewerIds: (detail.reviewers ?? []).map((person) => person.userId),
    labelIds: (detail.labels ?? []).map((label) => label.id),
    drill: drillRequestOf(detail.drill),
    version: detail.version,
  };
}

/**
 * The full update of `detail` with `changes` laid over it: every field the
 * detail holds, each changed field as given (null included), and the
 * detail's version, so a change saved by someone else meanwhile is refused
 * instead of overwritten.
 */
export function toTicketUpdateRequest(
  detail: TicketDetail,
  changes: TicketUpdateChanges
): TicketUpdateRequest {
  // A key left undefined keeps the value read; only null clears.
  const given: TicketUpdateChanges = Object.fromEntries(
    Object.entries(changes).filter(([, value]) => value !== undefined)
  );
  const request: TicketUpdateRequest = { ...requestOf(detail), ...given, version: detail.version };
  return {
    ...request,
    description: textOrNull(request.description),
    rca: textOrNull(request.rca),
    lessonsLearned: textOrNull(request.lessonsLearned),
  };
}

/**
 * Whether a write changes the status and nothing else. Such a write goes to
 * `PUT .../{ticketId}/status`, which takes no version, so a status move
 * never fails on an unrelated edit someone saved meanwhile.
 */
export function isStatusOnlyChange(
  changes: TicketUpdateChanges
): changes is TicketUpdateChanges & { status: string } {
  const keys: string[] = Object.keys(changes).filter(
    (key) => changes[key as keyof TicketUpdateChanges] !== undefined
  );
  return keys.length === 1 && keys[0] === "status" && typeof changes.status === "string";
}
