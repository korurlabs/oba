import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";
import { CiaLevelSchema, linkedControlSchema } from "@/features/compliance/schemas";

// ── Limits (mirror the runbook request on the server) ──────────────

export const RUNBOOK_TITLE_MAX_LENGTH = 255;
export const RUNBOOK_DESCRIPTION_MAX_LENGTH = 20000;
export const RUNBOOK_STEPS_MIN = 1;
export const RUNBOOK_STEPS_MAX = 50;
export const RUNBOOK_STEP_TITLE_MAX_LENGTH = 255;
export const RUNBOOK_STEP_INSTRUCTIONS_MAX_LENGTH = 5000;
export const RUNBOOK_STEP_COMMAND_MAX_LENGTH = 5000;
export const RUNBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH = 1000;
export const RUNBOOK_SEARCH_MAX_LENGTH = 255;
/** The longest key filter the server takes. */
export const RUNBOOK_KEY_MAX_LENGTH = 32;
/** The most controls, and the most assets, one runbook links. */
export const RUNBOOK_LINKS_MAX = 50;

// ── Error Codes ─────────────────────────────────────────────────────

/** Refusals of a runbook call that the client names in its own words. */
export const RUNBOOK_ERROR_CODES = {
  /** The runbook is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_032",
  /** Someone else saved the runbook after it was read (409). */
  versionOutdated: "KAZ_STA_037",
  /** Open drill tickets, vulnerabilities or playbooks still use the runbook, so it cannot go (409). */
  inUse: "KAZ_STA_040",
  /** The member's role is too low: a guest for any call, a member for a write (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
  /** A linked control was deleted or belongs to another organization (422). */
  controlNotFound: "KAZ_VAL_106",
  /** A linked asset is retired, not in the inventory, or of another organization (422). */
  assetNotLinkable: "KAZ_VAL_107",
} as const;

// ── Enum Schemas ────────────────────────────────────────────────────

/** The `sortBy` values the server accepts; `key` sorts by number, so KRBK-100 follows KRBK-99. */
export const RunbookSortBySchema = z.enum(["key", "title", "updatedAt"]);
export type RunbookSortBy = z.infer<typeof RunbookSortBySchema>;
export const RunbookSortBy = RunbookSortBySchema.enum;

export const RUNBOOK_SORT_BYS: readonly RunbookSortBy[] = RunbookSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** One step as the server stores it: a missing command is null, never blank. */
export const runbookStepSchema = z.object({
  title: z.string().trim().min(1).max(RUNBOOK_STEP_TITLE_MAX_LENGTH),
  instructions: z.string().trim().min(1).max(RUNBOOK_STEP_INSTRUCTIONS_MAX_LENGTH),
  command: z.string().trim().min(1).max(RUNBOOK_STEP_COMMAND_MAX_LENGTH).nullable(),
  expectedOutcome: z.string().trim().min(1).max(RUNBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH),
});

/**
 * Body of create: the steps in the order they are worked, and the controls
 * the runbook implements and the assets it acts on. The server requires both
 * lists, so an empty list is sent for none.
 */
export const runbookCreateRequestSchema = z.object({
  title: z.string().trim().min(1).max(RUNBOOK_TITLE_MAX_LENGTH),
  description: z.string().max(RUNBOOK_DESCRIPTION_MAX_LENGTH).nullable(),
  steps: z.array(runbookStepSchema).min(RUNBOOK_STEPS_MIN).max(RUNBOOK_STEPS_MAX),
  controlIds: z.array(z.string().min(1)).max(RUNBOOK_LINKS_MAX),
  assetIds: z.array(z.string().min(1)).max(RUNBOOK_LINKS_MAX),
});

/**
 * Body of the full edit: create plus the version that was read. A null
 * description clears it, and the control and asset lists replace the stored
 * links as a whole.
 */
export const runbookUpdateRequestSchema = runbookCreateRequestSchema.extend({
  version: z.number().int(),
});

/** Query of the list, which the server sends whole (no pages). */
export const runbookListParamsSchema = z.object({
  sortBy: RunbookSortBySchema,
  sortDirection: z.enum(["asc", "desc"]),
  search: z.string().max(RUNBOOK_SEARCH_MAX_LENGTH).optional(),
  /** Exact key, case ignored: at most one runbook, where `search` is partial. */
  key: z.string().max(RUNBOOK_KEY_MAX_LENGTH).optional(),
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * Builds the create and edit form schema with translated messages. `t` is the
 * `runbooks` translator. Every field holds text; an empty command means the
 * step has none.
 */
export const createRunbookFormSchema = (t: (key: string) => string) =>
  z.object({
    title: z
      .string()
      .trim()
      .min(1, t("errors.titleRequired"))
      .max(RUNBOOK_TITLE_MAX_LENGTH, t("errors.titleTooLong")),
    description: z
      .string()
      .trim()
      .max(RUNBOOK_DESCRIPTION_MAX_LENGTH, t("errors.descriptionTooLong")),
    steps: z
      .array(
        z.object({
          title: z
            .string()
            .trim()
            .min(1, t("errors.stepTitleRequired"))
            .max(RUNBOOK_STEP_TITLE_MAX_LENGTH, t("errors.stepTitleTooLong")),
          instructions: z
            .string()
            .trim()
            .min(1, t("errors.instructionsRequired"))
            .max(RUNBOOK_STEP_INSTRUCTIONS_MAX_LENGTH, t("errors.instructionsTooLong")),
          command: z
            .string()
            .trim()
            .max(RUNBOOK_STEP_COMMAND_MAX_LENGTH, t("errors.commandTooLong")),
          expectedOutcome: z
            .string()
            .trim()
            .min(1, t("errors.expectedOutcomeRequired"))
            .max(RUNBOOK_STEP_EXPECTED_OUTCOME_MAX_LENGTH, t("errors.expectedOutcomeTooLong")),
        })
      )
      .min(RUNBOOK_STEPS_MIN, t("errors.stepsRequired"))
      .max(RUNBOOK_STEPS_MAX, t("errors.stepsTooMany")),
    controlIds: z.array(z.string()).max(RUNBOOK_LINKS_MAX, t("errors.controlsTooMany")),
    assetIds: z.array(z.string()).max(RUNBOOK_LINKS_MAX, t("errors.assetsTooMany")),
  });

// ── Response Schemas ────────────────────────────────────────────────

/**
 * A stored step: the request shape plus its id. An edit replaces every step,
 * so the ids change on each save and are never sent back.
 */
export const runbookStepResponseSchema = runbookStepSchema.extend({
  id: z.string(),
});

/** A row of the list: the steps are only counted. */
export const runbookListItemSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number(),
  title: z.string(),
  stepCount: z.number(),
  updatedAt: instantSchema,
});

/** An inventory asset the runbook acts on. */
export const runbookAssetSchema = z.object({
  id: z.string(),
  key: z.string(),
  name: z.string(),
  /** Null while a level is unset, as on a discovered asset not yet reviewed. */
  criticality: CiaLevelSchema.nullable(),
});

export const runbookSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number(),
  title: z.string(),
  description: z.string().nullable(),
  steps: z.array(runbookStepResponseSchema),
  /** The controls the runbook implements, by control number. */
  controls: z.array(linkedControlSchema),
  /** The inventory assets the runbook acts on, by asset number. */
  assets: z.array(runbookAssetSchema),
  updatedById: z.string().nullable(),
  updatedByFirstName: z.string().nullable(),
  updatedByLastName: z.string().nullable(),
  createdAt: instantSchema,
  updatedAt: instantSchema,
  version: z.number(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type RunbookStep = z.infer<typeof runbookStepResponseSchema>;
export type RunbookAsset = z.infer<typeof runbookAssetSchema>;
export type RunbookCreateRequest = z.infer<typeof runbookCreateRequestSchema>;
export type RunbookUpdateRequest = z.infer<typeof runbookUpdateRequestSchema>;
export type RunbookListParams = z.infer<typeof runbookListParamsSchema>;
/** What the form fields hold. */
export type RunbookFormInput = z.input<ReturnType<typeof createRunbookFormSchema>>;
/** What the form submits after validation. */
export type RunbookFormValues = z.output<ReturnType<typeof createRunbookFormSchema>>;
export type RunbookListItem = z.infer<typeof runbookListItemSchema>;
export type Runbook = z.infer<typeof runbookSchema>;
