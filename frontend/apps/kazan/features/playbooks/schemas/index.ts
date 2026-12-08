import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";

// ── Limits (mirror the playbook request on the server) ──────────────

export const PLAYBOOK_TITLE_MAX_LENGTH = 255;
export const PLAYBOOK_DESCRIPTION_MAX_LENGTH = 20000;
export const PLAYBOOK_STEPS_MIN = 1;
export const PLAYBOOK_STEPS_MAX = 50;
export const PLAYBOOK_STEP_TITLE_MAX_LENGTH = 255;
export const PLAYBOOK_STEP_INSTRUCTIONS_MAX_LENGTH = 5000;
export const PLAYBOOK_STEP_COMMAND_MAX_LENGTH = 5000;
export const PLAYBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH = 1000;
export const PLAYBOOK_SEARCH_MAX_LENGTH = 255;
/** The longest key filter the server takes. */
export const PLAYBOOK_KEY_MAX_LENGTH = 32;

// ── Error Codes ─────────────────────────────────────────────────────

/** Refusals of a playbook call that the client names in its own words. */
export const PLAYBOOK_ERROR_CODES = {
  /** The playbook is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_032",
  /** Someone else saved the playbook after it was read (409). */
  versionOutdated: "KAZ_STA_037",
  /** Open drill tickets or vulnerabilities still use the playbook, so it cannot go (409). */
  inUse: "KAZ_STA_040",
  /** The member's role is too low: a guest for any call, a member for a write (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
} as const;

// ── Enum Schemas ────────────────────────────────────────────────────

/** The `sortBy` values the server accepts; `key` sorts by number, so KPBK-100 follows KPBK-99. */
export const PlaybookSortBySchema = z.enum(["key", "title", "updatedAt"]);
export type PlaybookSortBy = z.infer<typeof PlaybookSortBySchema>;
export const PlaybookSortBy = PlaybookSortBySchema.enum;

export const PLAYBOOK_SORT_BYS: readonly PlaybookSortBy[] = PlaybookSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** One step as the server stores it: a missing command is null, never blank. */
export const playbookStepSchema = z.object({
  title: z.string().trim().min(1).max(PLAYBOOK_STEP_TITLE_MAX_LENGTH),
  instructions: z.string().trim().min(1).max(PLAYBOOK_STEP_INSTRUCTIONS_MAX_LENGTH),
  command: z.string().trim().min(1).max(PLAYBOOK_STEP_COMMAND_MAX_LENGTH).nullable(),
  expectedOutcome: z.string().trim().min(1).max(PLAYBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH),
});

/** Body of create: the steps in the order they are worked. */
export const playbookCreateRequestSchema = z.object({
  title: z.string().trim().min(1).max(PLAYBOOK_TITLE_MAX_LENGTH),
  description: z.string().max(PLAYBOOK_DESCRIPTION_MAX_LENGTH).nullable(),
  steps: z.array(playbookStepSchema).min(PLAYBOOK_STEPS_MIN).max(PLAYBOOK_STEPS_MAX),
});

/** Body of the full edit: create plus the version that was read. A null description clears it. */
export const playbookUpdateRequestSchema = playbookCreateRequestSchema.extend({
  version: z.number().int(),
});

/** Query of the list, which the server sends whole (no pages). */
export const playbookListParamsSchema = z.object({
  sortBy: PlaybookSortBySchema,
  sortDirection: z.enum(["asc", "desc"]),
  search: z.string().max(PLAYBOOK_SEARCH_MAX_LENGTH).optional(),
  /** Exact key, case ignored: at most one playbook, where `search` is partial. */
  key: z.string().max(PLAYBOOK_KEY_MAX_LENGTH).optional(),
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * Builds the create and edit form schema with translated messages. `t` is the
 * `playbooks` translator. Every field holds text; an empty command means the
 * step has none.
 */
export const createPlaybookFormSchema = (t: (key: string) => string) =>
  z.object({
    title: z
      .string()
      .trim()
      .min(1, t("errors.titleRequired"))
      .max(PLAYBOOK_TITLE_MAX_LENGTH, t("errors.titleTooLong")),
    description: z
      .string()
      .trim()
      .max(PLAYBOOK_DESCRIPTION_MAX_LENGTH, t("errors.descriptionTooLong")),
    steps: z
      .array(
        z.object({
          title: z
            .string()
            .trim()
            .min(1, t("errors.stepTitleRequired"))
            .max(PLAYBOOK_STEP_TITLE_MAX_LENGTH, t("errors.stepTitleTooLong")),
          instructions: z
            .string()
            .trim()
            .min(1, t("errors.instructionsRequired"))
            .max(PLAYBOOK_STEP_INSTRUCTIONS_MAX_LENGTH, t("errors.instructionsTooLong")),
          command: z
            .string()
            .trim()
            .max(PLAYBOOK_STEP_COMMAND_MAX_LENGTH, t("errors.commandTooLong")),
          expectedOutcome: z
            .string()
            .trim()
            .min(1, t("errors.expectedOutcomeRequired"))
            .max(PLAYBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH, t("errors.expectedOutcomeTooLong")),
        })
      )
      .min(PLAYBOOK_STEPS_MIN, t("errors.stepsRequired"))
      .max(PLAYBOOK_STEPS_MAX, t("errors.stepsTooMany")),
  });

// ── Response Schemas ────────────────────────────────────────────────

/**
 * A stored step: the request shape plus its id. An edit replaces every step,
 * so the ids change on each save and are never sent back.
 */
export const playbookStepResponseSchema = playbookStepSchema.extend({
  id: z.string(),
});

/** A row of the list: the steps are only counted. */
export const playbookListItemSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number(),
  title: z.string(),
  stepCount: z.number(),
  updatedAt: instantSchema,
});

export const playbookSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number(),
  title: z.string(),
  description: z.string().nullable(),
  steps: z.array(playbookStepResponseSchema),
  updatedById: z.string().nullable(),
  updatedByFirstName: z.string().nullable(),
  updatedByLastName: z.string().nullable(),
  createdAt: instantSchema,
  updatedAt: instantSchema,
  version: z.number(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type PlaybookStep = z.infer<typeof playbookStepResponseSchema>;
export type PlaybookCreateRequest = z.infer<typeof playbookCreateRequestSchema>;
export type PlaybookUpdateRequest = z.infer<typeof playbookUpdateRequestSchema>;
export type PlaybookListParams = z.infer<typeof playbookListParamsSchema>;
/** What the form fields hold. */
export type PlaybookFormInput = z.input<ReturnType<typeof createPlaybookFormSchema>>;
/** What the form submits after validation. */
export type PlaybookFormValues = z.output<ReturnType<typeof createPlaybookFormSchema>>;
export type PlaybookListItem = z.infer<typeof playbookListItemSchema>;
export type Playbook = z.infer<typeof playbookSchema>;
