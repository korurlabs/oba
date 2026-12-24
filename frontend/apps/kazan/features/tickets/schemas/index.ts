import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";
import { type LabelResponse } from "@/features/labels/schemas";
import { projectListResponseSchema, type ProjectListResponse } from "@/features/projects/schemas";
import { MilestoneStatusSchema } from "@/features/milestones/schemas";
import { linkedControlSchema } from "@/features/compliance/schemas";
import {
  VulnerabilitySeveritySchema,
  VulnerabilityStatusSchema,
} from "@/features/vulnerabilities/schemas";
import { userKindFieldsSchema } from "@oba/shared/features/users/schema";

// ── Enum Schemas ───────────────────────────────────────────────────

export const TicketRelocationActionSchema = z.enum([
  "MOVE_TO_BACKLOG",
  "MOVE_TO_SPRINT",
  "DELETE",
]);
export type TicketRelocationAction = z.infer<typeof TicketRelocationActionSchema>;
export const TicketRelocationAction = TicketRelocationActionSchema.enum;

export const TicketTypeSchema = z.enum([
  "BUG",
  "FEATURE",
  "TECH_DEBT",
  "IMPROVEMENT",
  "INCIDENT",
  "PROBLEM",
  "REFACTOR",
  "DRILL",
  "EXPIRATION",
]);
export type TicketType = z.infer<typeof TicketTypeSchema>;
export const TicketType = TicketTypeSchema.enum;

/**
 * The kind of test a DRILL ticket runs. It decides what the drill names: a
 * procedure test follows a runbook, a response exercise works a playbook, and
 * a chaos experiment states its experiment in five fields and may name the
 * playbook whose response it puts under test.
 */
export const TicketDrillTypeSchema = z.enum([
  "PROCEDURE_TEST",
  "RESPONSE_EXERCISE",
  "CHAOS_EXPERIMENT",
]);
export type TicketDrillType = z.infer<typeof TicketDrillTypeSchema>;
export const TicketDrillType = TicketDrillTypeSchema.enum;

/**
 * How a drill ended against its success criteria. Apart from the ticket's
 * status: a failed drill is finished work, and is Done once this is recorded.
 */
export const TicketDrillOutcomeSchema = z.enum(["PASSED", "PARTIALLY_PASSED", "FAILED"]);
export type TicketDrillOutcome = z.infer<typeof TicketDrillOutcomeSchema>;

/** What runs out on an EXPIRATION ticket; each kind is renewed in its own way. */
export const TicketExpirationTypeSchema = z.enum([
  "CERTIFICATE",
  "DOMAIN",
  "CREDENTIAL",
  "SUBSCRIPTION",
  "LICENSE",
  "CONTRACT",
  "WARRANTY",
  "OTHER",
]);
export type TicketExpirationType = z.infer<typeof TicketExpirationTypeSchema>;
export const TicketExpirationType = TicketExpirationTypeSchema.enum;

export const TicketStatusSchema = z.enum([
  "TODO",
  "IN_PROGRESS",
  "WAITING_FOR_THIRD_PARTY",
  "IN_REVIEW",
  "DONE",
]);
export type TicketStatus = z.infer<typeof TicketStatusSchema>;
export const TicketStatus = TicketStatusSchema.enum;

export const TicketPrioritySchema = z.enum([
  "LOWEST",
  "LOW",
  "MEDIUM",
  "HIGH",
  "HIGHEST",
  "P1",
  "P2",
  "P3",
]);
export type TicketPriority = z.infer<typeof TicketPrioritySchema>;
export const TicketPriority = TicketPrioritySchema.enum;

export const SystemActorTypeSchema = z.enum(["ALERTMANAGER"]);
export type SystemActorType = z.infer<typeof SystemActorTypeSchema>;
export const SystemActorType = SystemActorTypeSchema.enum;

/**
 * Which sub-tickets come along when a parent moves. The server treats an
 * absent mode as `UNFINISHED`.
 */
export const SubTicketMoveModeSchema = z.enum(["NONE", "UNFINISHED", "SELECTED"]);
export type SubTicketMoveMode = z.infer<typeof SubTicketMoveModeSchema>;
export const SubTicketMoveMode = SubTicketMoveModeSchema.enum;

export const MissionRankSchema = z.enum([
  "XS",
  "S",
  "M",
  "L",
  "XL",
  "XXL",
]);
export type MissionRank = z.infer<typeof MissionRankSchema>;
export const MissionRank = MissionRankSchema.enum;

// ── Error codes the client reacts to ────────────────────────────────

export const TICKET_ERROR_CODES = {
  /**
   * A field of a ticket request failed validation (422), such as a create
   * without a Mission Rank. `errorValues` maps each field to its message.
   */
  validation: "GEN_VAL_001",
  /**
   * The ticket's control is not a control of this organization (422).
   * `errorValues.controlId` names the refused id.
   */
  controlNotFound: "KAZ_VAL_090",
  /**
   * The ticket's or drill's playbook is not a live playbook of this
   * organization (422). `errorValues.playbookId` names the refused id.
   */
  playbookNotFound: "KAZ_VAL_095",
  /** A playbook was sent on a ticket that is not an INCIDENT (422). */
  playbookNotAllowed: "KAZ_VAL_096",
  /**
   * The ticket's vulnerability is not a live vulnerability of this
   * organization (422). `errorValues.vulnerabilityId` names the refused id.
   */
  vulnerabilityNotFound: "KAZ_VAL_104",
  /** An EXPIRATION ticket was sent without its expiration details (422). */
  expirationRequired: "KAZ_VAL_116",
  /** Expiration details were sent on a ticket that is not an EXPIRATION (422). */
  expirationNotAllowed: "KAZ_VAL_117",
  /** The expiration's asset is not an inventory asset of this organization (422). */
  expirationAssetNotFound: "KAZ_VAL_118",
  /** A drill was set to Done while its outcome is not recorded (422). */
  drillOutcomeRequired: "KAZ_VAL_120",
} as const;

// ── Expiration limits (mirror `TicketExpirationRequest`) ──

/** Days before the expiry that the first reminder goes out. */
export const TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MIN = 1;
export const TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MAX = 365;
/** A quarter ahead: time for a purchase order or a supplier's notice period. */
export const TICKET_EXPIRATION_FIRST_REMINDER_DAYS_DEFAULT = 90;
/** Months from one expiry to the next of a recurring renewal. */
export const TICKET_EXPIRATION_RENEWAL_MONTHS_MIN = 1;
export const TICKET_EXPIRATION_RENEWAL_MONTHS_MAX = 120;

// ── Drill limits (mirror `TicketDrillRequest` and the ticket requests) ──

/** Months from completion to the next drill ticket. */
export const TICKET_DRILL_INTERVAL_MONTHS_MIN = 1;
export const TICKET_DRILL_INTERVAL_MONTHS_MAX = 36;
/** Most characters of each chaos experiment field, as the server stores them. */
export const TICKET_DRILL_HYPOTHESIS_MAX_LENGTH = 2000;
export const TICKET_DRILL_SCOPE_MAX_LENGTH = 5000;
export const TICKET_DRILL_ALLOWED_FAULTS_MAX_LENGTH = 2000;
export const TICKET_DRILL_ABORT_CONDITIONS_MAX_LENGTH = 2000;
export const TICKET_DRILL_ROLLBACK_MAX_LENGTH = 5000;
export const TICKET_DRILL_SCENARIO_MAX_LENGTH = 5000;
export const TICKET_DRILL_SUCCESS_CRITERIA_MAX_LENGTH = 5000;

// ── Request Schemas ─────────────────────────────────────────────────

/**
 * Drill details of a DRILL ticket. The server refuses them on any other type
 * (422 `KAZ_VAL_085`) and requires them on DRILL (422 `KAZ_VAL_084`). A null
 * interval makes the drill one-off. A procedure test needs `runbookId` and
 * takes no playbook and none of the five experiment fields; a response
 * exercise needs `playbookId` and takes no runbook and no experiment field; a
 * chaos experiment needs all five, takes no runbook and may take a playbook
 * (422 `KAZ_VAL_093` for a missing field, `KAZ_VAL_094` for a refused one).
 */
export const ticketDrillRequestSchema = z.object({
  type: TicketDrillTypeSchema,
  runbookId: z.string().optional(),
  playbookId: z.string().optional(),
  intervalMonths: z
    .number()
    .int()
    .min(TICKET_DRILL_INTERVAL_MONTHS_MIN)
    .max(TICKET_DRILL_INTERVAL_MONTHS_MAX)
    .nullable(),
  hypothesis: z.string().max(TICKET_DRILL_HYPOTHESIS_MAX_LENGTH).optional(),
  scope: z.string().max(TICKET_DRILL_SCOPE_MAX_LENGTH).optional(),
  allowedFaults: z.string().max(TICKET_DRILL_ALLOWED_FAULTS_MAX_LENGTH).optional(),
  abortConditions: z.string().max(TICKET_DRILL_ABORT_CONDITIONS_MAX_LENGTH).optional(),
  rollback: z.string().max(TICKET_DRILL_ROLLBACK_MAX_LENGTH).optional(),
  /** On any drill type, as is what follows; left out when blank, which the server refuses. */
  scenario: z.string().max(TICKET_DRILL_SCENARIO_MAX_LENGTH).optional(),
  successCriteria: z.string().max(TICKET_DRILL_SUCCESS_CRITERIA_MAX_LENGTH).optional(),
  /** Required to set the ticket to Done (422 `KAZ_VAL_120`). */
  outcome: TicketDrillOutcomeSchema.optional(),
});

/**
 * Expiration details: required on EXPIRATION (422 `KAZ_VAL_116`), refused on
 * any other type (422 `KAZ_VAL_117`). `expiresAt` is an instant in UTC with `Z`.
 */
export const ticketExpirationRequestSchema = z.object({
  type: TicketExpirationTypeSchema,
  expiresAt: z.string(),
  firstReminderDays: z
    .number()
    .int()
    .min(TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MIN)
    .max(TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MAX),
  /** Null for a one-off expiry. */
  renewalMonths: z
    .number()
    .int()
    .min(TICKET_EXPIRATION_RENEWAL_MONTHS_MIN)
    .max(TICKET_EXPIRATION_RENEWAL_MONTHS_MAX)
    .nullable(),
  assetId: z.string().nullable(),
});

export const ticketCreateRequestSchema = z.object({
  title: z.string().min(1).max(255),
  description: z.string().max(10000).optional(),
  type: TicketTypeSchema.optional(),
  priority: TicketPrioritySchema.optional(),
  status: TicketStatusSchema.optional(),
  weight: z.number().optional(),
  missionRank: MissionRankSchema,
  dueDate: z.string().nullable().optional(),
  rca: z.string().max(10000).optional(),
  lessonsLearned: z.string().max(10000).optional(),
  sprintId: z.string().optional(),
  backlogId: z.string().optional(),
  parentTicketId: z.string().optional(),
  projectId: z.string().optional(),
  milestoneId: z.string().optional(),
  /** The compliance control this ticket implements; for a drill, the control it exercises. */
  controlId: z.string().optional(),
  /** The vulnerability this ticket fixes. */
  vulnerabilityId: z.string().optional(),
  /** The playbook an incident follows; the server refuses it on any other type (422 `KAZ_VAL_096`). */
  playbookId: z.string().optional(),
  assigneeIds: z.array(z.string()).optional(),
  reviewerIds: z.array(z.string()).optional(),
  labelIds: z.array(z.string()).optional(),
  drill: ticketDrillRequestSchema.optional(),
  expiration: ticketExpirationRequestSchema.optional(),
});

/**
 * The whole ticket as it is to be stored (PUT .../tickets/{ticketId}): every
 * field is sent, null clears an optional field and `[]` empties a list. Build
 * it with `toTicketUpdateRequest` from the detail, so the fields a caller does
 * not change go back as they were read. `version` is the detail's version; a
 * ticket changed since is refused with 409 `KAZ_STA_043`. The placement
 * changes only through move, and a status alone through the status endpoint.
 */
export const ticketUpdateRequestSchema = z.object({
  title: z.string().min(1).max(255),
  /** Null removes it; the server refuses a blank text. */
  description: z.string().max(10000).nullable(),
  type: TicketTypeSchema,
  status: TicketStatusSchema,
  priority: TicketPrioritySchema,
  projectId: z.string().nullable(),
  milestoneId: z.string().nullable(),
  /** The compliance control the ticket implements; null detaches it. */
  controlId: z.string().nullable(),
  /** The vulnerability the ticket fixes; null detaches it. */
  vulnerabilityId: z.string().nullable(),
  /** The playbook an incident follows; the server refuses it on any other type (422 `KAZ_VAL_096`). */
  playbookId: z.string().nullable(),
  /** Null makes the ticket a top-level ticket. */
  parentTicketId: z.string().nullable(),
  /** Required; the server refuses a missing value or one outside 0 to 100 (422). */
  percentage: z.number().int().min(0).max(100),
  weight: z.number().nullable(),
  missionRank: MissionRankSchema,
  rca: z.string().max(10000).nullable(),
  lessonsLearned: z.string().max(10000).nullable(),
  dueDate: z.string().nullable(),
  assigneeIds: z.array(z.string()),
  reviewerIds: z.array(z.string()),
  labelIds: z.array(z.string()),
  /** Required for a DRILL ticket and refused on any other type; replaces the stored details whole. */
  drill: ticketDrillRequestSchema.nullable(),
  /** Required for an EXPIRATION ticket and refused on any other type; replaces the stored details whole. */
  expiration: ticketExpirationRequestSchema.nullable(),
  version: z.number().int(),
});

/** A status change alone (PUT .../tickets/{ticketId}/status); it carries no version. */
export const ticketStatusUpdateRequestSchema = z.object({
  status: TicketStatusSchema,
});

// ── Form Schema (used by the ticket form for client-side validation) ──

/** An empty number input reports "", which means "not set" for an optional number. */
const emptyToUndefined = (value: unknown) =>
  value === "" || value === null ? undefined : value;

/** The form fields of a chaos experiment, in request order. */
export const TICKET_DRILL_CHAOS_FORM_FIELDS = [
  "drillHypothesis",
  "drillScope",
  "drillAllowedFaults",
  "drillAbortConditions",
  "drillRollback",
] as const;
export type TicketDrillChaosFormField = (typeof TICKET_DRILL_CHAOS_FORM_FIELDS)[number];

/** The i18n key of each chaos field's "required" message. */
const CHAOS_FIELD_REQUIRED_MESSAGES: readonly (readonly [TicketDrillChaosFormField, string])[] = [
  ["drillHypothesis", "ticket.drill.hypothesisRequired"],
  ["drillScope", "ticket.drill.scopeRequired"],
  ["drillAllowedFaults", "ticket.drill.allowedFaultsRequired"],
  ["drillAbortConditions", "ticket.drill.abortConditionsRequired"],
  ["drillRollback", "ticket.drill.rollbackRequired"],
];

export const ticketFormSchema = z
  .object({
  title: z.string().min(1).max(255),
  description: z.string().max(10000).optional(),
  type: TicketTypeSchema,
  priority: TicketPrioritySchema,
  status: TicketStatusSchema.optional(),
  assigneeIds: z.array(z.string()).optional(),
  reviewerIds: z.array(z.string()).optional(),
  /**
   * Manual progress, edit mode only. Coerced because the form edits it in a
   * number `<input>`, which reports a string. The messages are i18n keys,
   * resolved by `FormMessage`.
   */
  percentage: z.coerce
    .number()
    .int("ticket.fields.percentageRange")
    .min(0, "ticket.fields.percentageRange")
    .max(100, "ticket.fields.percentageRange")
    .optional(),
  weight: z.coerce.number().min(1).optional(),
  /** Required: every ticket carries a size estimate. The message is an i18n key, resolved by `FormMessage`. */
  missionRank: z.enum(MissionRankSchema.options, { error: "ticket.fields.missionRankRequired" }),
  dueDate: z.date().nullable().optional(),
  projectId: z.string().optional(),
  /** A milestone id, or `TICKET_NO_MILESTONE_VALUE` for "no milestone". */
  milestoneId: z.string().optional(),
  /** A control id, or `TICKET_NO_CONTROL_VALUE` for "no control". */
  controlId: z.string().optional(),
  /** A vulnerability id, or `TICKET_NO_VULNERABILITY_VALUE` for "no vulnerability". */
  vulnerabilityId: z.string().optional(),
  /** An INCIDENT's playbook id, or `TICKET_NO_PLAYBOOK_VALUE` for "no playbook". */
  playbookId: z.string().optional(),
  labelIds: z.array(z.string()).optional(),
  parentId: z.string().optional(),
  /**
   * Placement control (edit mode). Either a sprint id, or
   * `TICKET_BACKLOG_SPRINT_VALUE` for "in the board's backlog, no sprint".
   * Undefined means the current placement is not known yet, in which case
   * the form leaves it alone on save rather than guessing.
   */
  sprintId: z.string().optional(),
  /** Drill fields, used and sent only while the type is DRILL. */
  drillType: TicketDrillTypeSchema.optional(),
  drillRunbookId: z.string().optional(),
  /**
   * The playbook a response exercise works, or the response a chaos
   * experiment puts under test. A procedure test names none.
   */
  drillPlaybookId: z.string().optional(),
  /** Empty for a one-off drill. The message is an i18n key, resolved by `FormMessage`. */
  drillIntervalMonths: z.preprocess(
    emptyToUndefined,
    z.coerce
      .number()
      .int("ticket.drill.intervalRange")
      .min(TICKET_DRILL_INTERVAL_MONTHS_MIN, "ticket.drill.intervalRange")
      .max(TICKET_DRILL_INTERVAL_MONTHS_MAX, "ticket.drill.intervalRange")
      .optional(),
  ),
  /** The chaos experiment, used and sent only while the drill type is CHAOS_EXPERIMENT. */
  drillHypothesis: z
    .string()
    .max(TICKET_DRILL_HYPOTHESIS_MAX_LENGTH, "ticket.drill.hypothesisTooLong")
    .optional(),
  drillScope: z.string().max(TICKET_DRILL_SCOPE_MAX_LENGTH, "ticket.drill.scopeTooLong").optional(),
  drillAllowedFaults: z
    .string()
    .max(TICKET_DRILL_ALLOWED_FAULTS_MAX_LENGTH, "ticket.drill.allowedFaultsTooLong")
    .optional(),
  drillAbortConditions: z
    .string()
    .max(TICKET_DRILL_ABORT_CONDITIONS_MAX_LENGTH, "ticket.drill.abortConditionsTooLong")
    .optional(),
  drillRollback: z
    .string()
    .max(TICKET_DRILL_ROLLBACK_MAX_LENGTH, "ticket.drill.rollbackTooLong")
    .optional(),
  /** What any drill rehearses, when it passes and how it ended. */
  drillScenario: z
    .string()
    .max(TICKET_DRILL_SCENARIO_MAX_LENGTH, "ticket.drill.scenarioTooLong")
    .optional(),
  drillSuccessCriteria: z
    .string()
    .max(TICKET_DRILL_SUCCESS_CRITERIA_MAX_LENGTH, "ticket.drill.successCriteriaTooLong")
    .optional(),
  drillOutcome: z.preprocess(emptyToUndefined, TicketDrillOutcomeSchema.optional()),
  /** Expiration fields, used and sent only while the type is EXPIRATION. */
  expirationType: TicketExpirationTypeSchema.optional(),
  /** The picked day; it is sent as the end of that day in the viewer's zone. */
  expirationExpiresOn: z.date().nullable().optional(),
  /** The message is an i18n key, resolved by `FormMessage`. */
  expirationFirstReminderDays: z.preprocess(
    emptyToUndefined,
    z.coerce
      .number()
      .int("ticket.expiration.firstReminderRange")
      .min(TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MIN, "ticket.expiration.firstReminderRange")
      .max(TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MAX, "ticket.expiration.firstReminderRange")
      .optional(),
  ),
  /** Empty for a one-off expiry. */
  expirationRenewalMonths: z.preprocess(
    emptyToUndefined,
    z.coerce
      .number()
      .int("ticket.expiration.renewalRange")
      .min(TICKET_EXPIRATION_RENEWAL_MONTHS_MIN, "ticket.expiration.renewalRange")
      .max(TICKET_EXPIRATION_RENEWAL_MONTHS_MAX, "ticket.expiration.renewalRange")
      .optional(),
  ),
  expirationAssetId: z.string().optional(),
  })
  // The fields a drill needs, as the server checks them: a drill type on every
  // DRILL ticket (422 KAZ_VAL_084), then a runbook for a procedure test, a
  // playbook for a response exercise, and the five experiment fields, not
  // blank, for a chaos experiment (422 KAZ_VAL_093).
  .superRefine((values, ctx) => {
    // An EXPIRATION ticket needs its type, expiry and first reminder (422 KAZ_VAL_116).
    if (values.type === "EXPIRATION") {
      if (!values.expirationType) {
        ctx.addIssue({
          code: "custom",
          path: ["expirationType"],
          message: "ticket.expiration.typeRequired",
        });
      }
      if (!values.expirationExpiresOn) {
        ctx.addIssue({
          code: "custom",
          path: ["expirationExpiresOn"],
          message: "ticket.expiration.expiresOnRequired",
        });
      }
      if (values.expirationFirstReminderDays === undefined) {
        ctx.addIssue({
          code: "custom",
          path: ["expirationFirstReminderDays"],
          message: "ticket.expiration.firstReminderRange",
        });
      }
    }
    if (values.type !== "DRILL") return;
    if (!values.drillType) {
      ctx.addIssue({ code: "custom", path: ["drillType"], message: "ticket.drill.typeRequired" });
    }
    if (values.drillType === "PROCEDURE_TEST" && !values.drillRunbookId) {
      ctx.addIssue({
        code: "custom",
        path: ["drillRunbookId"],
        message: "ticket.drill.runbookRequired",
      });
    }
    if (values.drillType === "RESPONSE_EXERCISE" && !values.drillPlaybookId) {
      ctx.addIssue({
        code: "custom",
        path: ["drillPlaybookId"],
        message: "ticket.drill.playbookRequired",
      });
    }
    if (values.drillType === "CHAOS_EXPERIMENT") {
      for (const [field, message] of CHAOS_FIELD_REQUIRED_MESSAGES) {
        if (!values[field]?.trim()) {
          ctx.addIssue({ code: "custom", path: [field], message });
        }
      }
    }
  });

export type TicketFormValues = z.infer<typeof ticketFormSchema>;

/**
 * `sprintId` form value meaning "the board's backlog, i.e. no sprint".
 *
 * A sentinel rather than an empty string because an empty string is what a
 * Radix Select reports for "nothing chosen", and the two must stay
 * distinguishable: "move to backlog" is an action, "not chosen" is not.
 * Sprint ids are UUIDs, so the literal can never collide with one.
 */
export const TICKET_BACKLOG_SPRINT_VALUE = "__backlog__";

/**
 * `milestoneId` form value meaning "no milestone". A sentinel for the same
 * reason as `TICKET_BACKLOG_SPRINT_VALUE`: an empty string is "not chosen".
 */
export const TICKET_NO_MILESTONE_VALUE = "__none__";

/**
 * `controlId` form value meaning "no control", for the same reason as
 * `TICKET_NO_MILESTONE_VALUE`. Control ids are UUIDs, so it cannot collide.
 */
export const TICKET_NO_CONTROL_VALUE = "__none__";

/**
 * `vulnerabilityId` form value meaning "no vulnerability", for the same reason
 * as `TICKET_NO_MILESTONE_VALUE`. Vulnerability ids are UUIDs, so it cannot collide.
 */
export const TICKET_NO_VULNERABILITY_VALUE = "__none__";

/**
 * `playbookId` form value meaning "no playbook", for the same reason as
 * `TICKET_NO_MILESTONE_VALUE`. Playbook ids are UUIDs, so it cannot collide.
 */
export const TICKET_NO_PLAYBOOK_VALUE = "__none__";

export const ticketMoveRequestSchema = z.object({
  sprintId: z.string().optional(),
  backlogId: z.string().optional(),
  /**
   * Display order the ticket takes on its board, with the server's shift of
   * the tickets between its old and new order. Omitted keeps its current order.
   */
  order: z.number().int().min(0).optional(),
  /** Absent means `UNFINISHED`: the unfinished sub-tickets placed with the ticket come along. */
  subTicketMode: SubTicketMoveModeSchema.optional(),
  /** Only with `SELECTED`; the server refuses ids with any other mode (KAZ_VAL_057). */
  subTicketIds: z.array(z.string()).optional(),
});

export const ticketBulkMoveRequestSchema = z.object({
  ticketIds: z.array(z.string()).min(1),
  action: z.enum(["MOVE_TO_BACKLOG", "MOVE_TO_SPRINT"]), // DELETE not allowed for bulk
  targetSprintId: z.string().optional(),
  targetBoardId: z.string().optional(),
  /** Ignored for a ticket that changes board: it always carries its whole subtree. */
  subTicketMode: SubTicketMoveModeSchema.optional(),
  /** Only with `SELECTED`; the server refuses ids with any other mode (KAZ_VAL_057). */
  subTicketIds: z.array(z.string()).optional(),
  /**
   * On a move to another board, true leaves the direct sub-tickets on their
   * board as top-level tickets instead of taking the whole subtree along.
   */
  detachSubTickets: z.boolean().optional(),
});

export const ticketBulkMoveResponseSchema = z.object({
  movedCount: z.number(),
  /** Keys (after the move) of tickets whose milestone does not relate to the target board. */
  milestoneClearedTicketKeys: z.array(z.string()),
});

export const ticketOrderUpdateRequestSchema = z.object({
  order: z.number(),
});

export const ticketQueryRequestSchema = z.object({
  search: z.string().optional(),
  statuses: z.array(TicketStatusSchema).optional(),
  types: z.array(TicketTypeSchema).optional(),
  priorities: z.array(TicketPrioritySchema).optional(),
  assigneeIds: z.array(z.string()).optional(),
  reviewerIds: z.array(z.string()).optional(),
  sprintId: z.string().optional(),
  backlogId: z.string().optional(),
  projectId: z.string().optional(),
  milestoneId: z.string().optional(),
  controlId: z.string().optional(),
  vulnerabilityId: z.string().optional(),
  labelIds: z.array(z.string()).optional(),
  dueDateStart: z.string().optional(),
  dueDateEnd: z.string().optional(),
  includeAllBoards: z.boolean().optional(),
  sortBy: z.string().optional(),
  sortDirection: z.string().optional(),
});

// ── Response Schemas ────────────────────────────────────────────────

export const ticketCreatedByResponseSchema = z.object({
  userId: z.string(),
  email: z.string(),
  firstName: z.string(),
  lastName: z.string(),
});

export const ticketCreatedBySystemActorResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  type: SystemActorTypeSchema,
});

export const ticketAssigneeResponseSchema = z.object({
  id: z.string(),
  userId: z.string(),
  email: z.string(),
  firstName: z.string(),
  lastName: z.string(),
  /** An assignee may be an agent; the ticket views mark it as one. */
  ...userKindFieldsSchema.shape,
});

export const ticketReviewerResponseSchema = z.object({
  id: z.string(),
  userId: z.string(),
  email: z.string(),
  firstName: z.string(),
  lastName: z.string(),
});

export const ticketBoardResponseSchema = z.object({
  id: z.string(),
  prefix: z.string(),
  /** URL segment of the ticket's board, which the ticket page path names. */
  slug: z.string(),
  icon: z.string().nullable().optional(),
  color: z.string().nullable().optional(),
  name: z.string(),
});

/**
 * The compliance control a ticket implements. The server sends null both for
 * a ticket without a control and to a reader who may not read compliance
 * (a guest), so null never proves that the ticket has no control.
 */
export const ticketControlResponseSchema = linkedControlSchema;

/**
 * The vulnerability a ticket fixes. The server sends null for a ticket without
 * one, once the vulnerability is deleted, and to a guest, who may not read
 * vulnerabilities, so null never proves that the ticket fixes none.
 */
export const ticketVulnerabilityResponseSchema = z.object({
  id: z.string(),
  key: z.string(),
  title: z.string(),
  severity: VulnerabilitySeveritySchema,
  status: VulnerabilityStatusSchema,
});

export const ticketMilestoneResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  status: MilestoneStatusSchema,
  targetDate: z.string(),
  boardId: z.string(),
});

/**
 * A ticket's own sprint. `status` is a plain string to avoid a circular
 * import with the sprints feature, whose schemas import from this module.
 */
export const ticketSprintResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  status: z.string(),
});

/** Where one sub-ticket of a parent is planned: `sprint` is null in the backlog. */
export const ticketSubTicketPlacementResponseSchema = z.object({
  id: z.string(),
  status: TicketStatusSchema,
  sprint: ticketSprintResponseSchema.nullable().optional(),
});

/**
 * The parent of a sub-ticket, as a list row carries it. A sub-ticket can be
 * planned apart from its parent, so a list may hold the sub-ticket without
 * the parent; this is what the list shows above it. `subTickets` lists every
 * direct sub-ticket of the parent, wherever it is planned.
 */
export const ticketParentResponseSchema = z.object({
  id: z.string(),
  key: z.string(),
  title: z.string(),
  status: TicketStatusSchema,
  type: TicketTypeSchema,
  subTickets: z.array(ticketSubTicketPlacementResponseSchema),
});

/** A comment on a ticket. An agent author has no last name, so the author's name parts are nullable. */
export const ticketCommentResponseSchema = z.object({
  id: z.string(),
  createdAt: z.string(),
  updatedAt: z.string(),
  content: z.string(),
  authorId: z.string(),
  authorEmail: z.string().nullable(),
  authorFirstName: z.string().nullable(),
  authorLastName: z.string().nullable(),
});

export const ticketListResponseSchema: z.ZodType<TicketListResponseRaw> = z.object({
  id: z.string(),
  createdAt: z.string(),
  title: z.string(),
  key: z.string(),
  displayOrder: z.number(),
  type: TicketTypeSchema,
  status: TicketStatusSchema,
  priority: TicketPrioritySchema,
  missionRank: MissionRankSchema,
  percentage: z.number(),
  weight: z.number().nullable().optional(),
  dueDate: z.string().nullable().optional(),
  createdBy: ticketCreatedByResponseSchema.nullable().optional(),
  createdBySystemActor: ticketCreatedBySystemActorResponseSchema.nullable().optional(),
  assignees: z.array(ticketAssigneeResponseSchema).nullable().optional(),
  reviewers: z.array(ticketReviewerResponseSchema).nullable().optional(),
  project: projectListResponseSchema.nullable().optional(),
  milestone: ticketMilestoneResponseSchema.nullable().optional(),
  control: ticketControlResponseSchema.nullable().optional(),
  vulnerability: ticketVulnerabilityResponseSchema.nullable().optional(),
  board: ticketBoardResponseSchema.nullable().optional(),
  parentTicketId: z.string().nullable().optional(),
  subTickets: z.lazy(() => z.array(ticketListResponseSchema)).nullable().optional(),
  labels: z.array(z.custom<LabelResponse>()).nullable().optional(),
  /** The ticket's own sprint; null in the backlog. */
  sprint: ticketSprintResponseSchema.nullable().optional(),
  /** Null for a top-level ticket. */
  parentTicket: ticketParentResponseSchema.nullable().optional(),
  /** Drill type of a DRILL ticket; only the cross-board list sends it. */
  drillType: TicketDrillTypeSchema.nullable().optional(),
  /** What runs out on an EXPIRATION ticket; null on other types. */
  expirationType: TicketExpirationTypeSchema.nullable().optional(),
  /** The expiry instant of an EXPIRATION ticket; null on other types. */
  expiresAt: instantSchema.nullable().optional(),
});

// Helper type for the recursive schema definition
type TicketListResponseRaw = {
  id: string;
  createdAt: string;
  title: string;
  key: string;
  displayOrder: number;
  type: TicketType;
  status: TicketStatus;
  priority: TicketPriority;
  missionRank: MissionRank;
  percentage: number;
  weight?: number | null;
  dueDate?: string | null;
  createdBy?: z.infer<typeof ticketCreatedByResponseSchema> | null;
  createdBySystemActor?: z.infer<typeof ticketCreatedBySystemActorResponseSchema> | null;
  assignees?: z.infer<typeof ticketAssigneeResponseSchema>[] | null;
  reviewers?: z.infer<typeof ticketReviewerResponseSchema>[] | null;
  project?: ProjectListResponse | null;
  milestone?: z.infer<typeof ticketMilestoneResponseSchema> | null;
  control?: z.infer<typeof ticketControlResponseSchema> | null;
  vulnerability?: z.infer<typeof ticketVulnerabilityResponseSchema> | null;
  board?: z.infer<typeof ticketBoardResponseSchema> | null;
  parentTicketId?: string | null;
  subTickets?: TicketListResponseRaw[] | null;
  labels?: LabelResponse[] | null;
  sprint?: z.infer<typeof ticketSprintResponseSchema> | null;
  parentTicket?: z.infer<typeof ticketParentResponseSchema> | null;
  drillType?: TicketDrillType | null;
  expirationType?: TicketExpirationType | null;
  expiresAt?: string | null;
};

/**
 * Drill details of a DRILL ticket. The runbook is set on a procedure test
 * only; the playbook on a response exercise, and on a chaos experiment that
 * names the response under test. A key and title are null when the runbook or
 * playbook was deleted.
 * The five experiment fields are set on a chaos experiment only. `next*` is
 * set once this ticket's completion opened the next drill ticket.
 */
export const ticketDrillResponseSchema = z.object({
  type: TicketDrillTypeSchema,
  runbookId: z.string().nullable().optional(),
  runbookKey: z.string().nullable().optional(),
  runbookTitle: z.string().nullable().optional(),
  playbookId: z.string().nullable().optional(),
  playbookKey: z.string().nullable().optional(),
  playbookTitle: z.string().nullable().optional(),
  intervalMonths: z.number().nullable().optional(),
  hypothesis: z.string().nullable().optional(),
  scope: z.string().nullable().optional(),
  allowedFaults: z.string().nullable().optional(),
  abortConditions: z.string().nullable().optional(),
  rollback: z.string().nullable().optional(),
  scenario: z.string().nullable().optional(),
  successCriteria: z.string().nullable().optional(),
  outcome: TicketDrillOutcomeSchema.nullable().optional(),
  previousTicketId: z.string().nullable().optional(),
  previousTicketKey: z.string().nullable().optional(),
  nextTicketId: z.string().nullable().optional(),
  nextTicketKey: z.string().nullable().optional(),
});

/**
 * Expiration details of an EXPIRATION ticket. The asset key and name are null
 * for a reader below MEMBER or a deleted asset. `previous*` is set on a ticket
 * a renewal opened, `next*` once this ticket's completion opened the next one.
 */
export const ticketExpirationResponseSchema = z.object({
  type: TicketExpirationTypeSchema,
  expiresAt: instantSchema,
  firstReminderDays: z.number(),
  renewalMonths: z.number().nullable().optional(),
  assetId: z.string().nullable().optional(),
  assetKey: z.string().nullable().optional(),
  assetName: z.string().nullable().optional(),
  previousTicketId: z.string().nullable().optional(),
  previousTicketKey: z.string().nullable().optional(),
  nextTicketId: z.string().nullable().optional(),
  nextTicketKey: z.string().nullable().optional(),
});

/**
 * One reminder email of an EXPIRATION ticket: who got it, at which step
 * (days before the expiry), for which expiry and when it was queued. The
 * names come from the profile, also after the person was deleted, and each
 * is null when the profile has none; no email is sent.
 */
export const ticketExpirationReminderResponseSchema = z.object({
  recipientId: z.string(),
  recipientFirstName: z.string().nullable(),
  recipientLastName: z.string().nullable(),
  leadDays: z.number(),
  expiresAt: instantSchema,
  sentAt: instantSchema,
});

export const ticketExpirationRecipientResponseSchema = z.object({
  userId: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
});

/** A step still to go out; a `dueAt` in the past means the next daily run. */
export const ticketExpirationPlannedReminderResponseSchema = z.object({
  leadDays: z.number(),
  dueAt: instantSchema,
  recipients: z.array(ticketExpirationRecipientResponseSchema),
});

export const ticketExpirationRemindersResponseSchema = z.object({
  sent: z.array(ticketExpirationReminderResponseSchema),
  planned: z.array(ticketExpirationPlannedReminderResponseSchema),
});

// NOTE: LabelResponse is imported as a type from labels/schemas.
// We use z.custom<LabelResponse>() to avoid circular schema dependencies.
export const ticketDetailResponseSchema = z.object({
  id: z.string(),
  createdAt: z.string(),
  updatedAt: z.string(),
  title: z.string(),
  description: z.string().nullable().optional(),
  key: z.string(),
  displayOrder: z.number(),
  type: TicketTypeSchema,
  status: TicketStatusSchema,
  priority: TicketPrioritySchema,
  missionRank: MissionRankSchema.nullable().optional(),
  percentage: z.number(),
  weight: z.number().nullable().optional(),
  dueDate: z.string().nullable().optional(),
  rca: z.string().nullable().optional(),
  lessonsLearned: z.string().nullable().optional(),
  createdBy: ticketCreatedByResponseSchema.nullable().optional(),
  createdBySystemActor: ticketCreatedBySystemActorResponseSchema.nullable().optional(),
  assignees: z.array(ticketAssigneeResponseSchema).nullable().optional(),
  reviewers: z.array(ticketReviewerResponseSchema).nullable().optional(),
  project: projectListResponseSchema.nullable().optional(),
  milestone: ticketMilestoneResponseSchema.nullable().optional(),
  control: ticketControlResponseSchema.nullable().optional(),
  vulnerability: ticketVulnerabilityResponseSchema.nullable().optional(),
  board: ticketBoardResponseSchema.nullable().optional(),
  parentTicketId: z.string().nullable().optional(),
  subTickets: z.array(ticketListResponseSchema).nullable().optional(),
  labels: z.array(z.custom<LabelResponse>()).nullable().optional(),
  // Placement. Exactly one of these is set on a well-formed ticket (the
  // backend enforces the XOR via VAL_TICKET_PLACEMENT), which is why each is
  // individually nullable. `TicketDetailResponse` returns both components for
  // every ticket, sub-tickets included, so the ticket form reads placement
  // from here and nowhere else.
  // `status` is typed as a plain string to avoid a circular import with
  // the sprints feature, whose schemas import from this module.
  sprint: z
    .object({ id: z.string(), name: z.string(), status: z.string() })
    .nullable()
    .optional(),
  backlog: z.object({ id: z.string() }).nullable().optional(),
  /** Null unless the type is DRILL. */
  drill: ticketDrillResponseSchema.nullable().optional(),
  /** Null unless the type is EXPIRATION. */
  expiration: ticketExpirationResponseSchema.nullable().optional(),
  /** The playbook an INCIDENT follows; key and title are null when it was deleted. */
  playbookId: z.string().nullable().optional(),
  playbookKey: z.string().nullable().optional(),
  playbookTitle: z.string().nullable().optional(),
  hasAgentRuns: z.boolean(),
  /** Sent back with a full update, so a change saved meanwhile is refused instead of overwritten. */
  version: z.number(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type TicketCreateRequest = z.infer<typeof ticketCreateRequestSchema>;
export type TicketUpdateRequest = z.infer<typeof ticketUpdateRequestSchema>;
export type TicketStatusUpdateRequest = z.infer<typeof ticketStatusUpdateRequestSchema>;
export type TicketMoveRequest = z.infer<typeof ticketMoveRequestSchema>;
export type TicketBulkMoveRequest = z.infer<typeof ticketBulkMoveRequestSchema>;
export type TicketBulkMoveResponse = z.infer<typeof ticketBulkMoveResponseSchema>;
export type TicketMilestoneResponse = z.infer<typeof ticketMilestoneResponseSchema>;
export type TicketControlResponse = z.infer<typeof ticketControlResponseSchema>;
export type TicketVulnerabilityResponse = z.infer<typeof ticketVulnerabilityResponseSchema>;
export type TicketOrderUpdateRequest = z.infer<
  typeof ticketOrderUpdateRequestSchema
>;
export type TicketQueryRequest = z.infer<typeof ticketQueryRequestSchema>;
export type TicketDetailResponse = z.infer<typeof ticketDetailResponseSchema>;
export type TicketDrillRequest = z.infer<typeof ticketDrillRequestSchema>;
export type TicketDrillResponse = z.infer<typeof ticketDrillResponseSchema>;
export type TicketExpirationRequest = z.infer<typeof ticketExpirationRequestSchema>;
export type TicketExpirationResponse = z.infer<typeof ticketExpirationResponseSchema>;
export type TicketExpirationRemindersResponse = z.infer<
  typeof ticketExpirationRemindersResponseSchema
>;
export type TicketExpirationRecipientResponse = z.infer<
  typeof ticketExpirationRecipientResponseSchema
>;
export type TicketListResponse = z.infer<typeof ticketListResponseSchema>;
export type TicketCreatedByResponse = z.infer<
  typeof ticketCreatedByResponseSchema
>;
export type TicketCreatedBySystemActorResponse = z.infer<
  typeof ticketCreatedBySystemActorResponseSchema
>;
export type TicketAssigneeResponse = z.infer<
  typeof ticketAssigneeResponseSchema
>;
export type TicketReviewerResponse = z.infer<
  typeof ticketReviewerResponseSchema
>;
export type TicketBoardResponse = z.infer<typeof ticketBoardResponseSchema>;
export type TicketCommentResponse = z.infer<typeof ticketCommentResponseSchema>;
export type TicketSprintResponse = z.infer<typeof ticketSprintResponseSchema>;
export type TicketSubTicketPlacementResponse = z.infer<
  typeof ticketSubTicketPlacementResponseSchema
>;
export type TicketParentResponse = z.infer<typeof ticketParentResponseSchema>;
