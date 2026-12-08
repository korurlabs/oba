import { z } from "zod";
import { dateOnlySchema, instantSchema } from "@oba/shared/lib/date-schemas";

// ── Limits (mirror the control request on the server) ─────────────────

export const CONTROL_NAME_MAX_LENGTH = 255;
export const CONTROL_TEXT_MAX_LENGTH = 5000;
export const CONTROL_WEIGHT_MIN = 1;
export const CONTROL_WEIGHT_MAX = 100;

/** Days of history the overview's trend shows; the server accepts 1 to 365. */
export const COMPLIANCE_SCORE_TREND_DAYS = 30;

// ── Statement of Applicability ──────────────────────────────────────

/** The one framework the Statement of Applicability page shows. */
export const ISO27001_FRAMEWORK_KEY = "ISO27001:2022";

/** Limit of an applicability justification, as on the server. */
export const JUSTIFICATION_MAX_LENGTH = 2000;

// ── Error Codes ─────────────────────────────────────────────────────

/** Refusals of a control write that the client names in its own words. */
export const CONTROL_ERROR_CODES = {
  /** Another control of the organization has this name (409). */
  duplicateName: "KAZ_STA_020",
  /** The control is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_020",
  /** The member is not an organization admin (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
  /** Someone changed the control after this copy was read (409); nothing was written. */
  stale: "KAZ_STA_031",
} as const;

/** Refusals of an applicability write that the client names in its own words. */
export const APPLICABILITY_ERROR_CODES = {
  /** The requirement is gone (404). */
  notFound: "KAZ_NOT_024",
  /** Not applicable without a justification (422). */
  justificationRequired: "KAZ_VAL_067",
  /** The member is not an organization admin (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
} as const;

// ── Enum Schemas ────────────────────────────────────────────────────

/** Declaration order is display order, as on the server. */
export const ControlCategorySchema = z.enum([
  "IDENTITY",
  "OFFICE",
  "NETWORK_EDGE",
  "CLOUD_PLATFORM",
  "APPLICATIONS",
  "DATA",
  "DEVICES",
  "DEVELOPMENT_SUPPLY_CHAIN",
  "DETECTION_RESPONSE",
  "COMPLIANCE",
]);
export type ControlCategory = z.infer<typeof ControlCategorySchema>;
export const ControlCategory = ControlCategorySchema.enum;

/** The categories in display order. */
export const CONTROL_CATEGORIES: readonly ControlCategory[] = ControlCategorySchema.options;

/**
 * Result of a control. `NO_LICENSE` and `NOT_APPLICABLE` carry no score factor,
 * so they neither raise nor lower the score.
 */
export const ControlOutcomeSchema = z.enum([
  "TODO",
  "PASS",
  "PARTIAL",
  "FAIL",
  "NO_LICENSE",
  "NOT_APPLICABLE",
]);
export type ControlOutcome = z.infer<typeof ControlOutcomeSchema>;
export const ControlOutcome = ControlOutcomeSchema.enum;

export const CONTROL_OUTCOMES: readonly ControlOutcome[] = ControlOutcomeSchema.options;

/** Workflow state of a control; it never affects the score. */
export const ControlStatusSchema = z.enum(["NOT_STARTED", "IN_PROGRESS", "DONE", "NOT_APPLICABLE"]);
export type ControlStatus = z.infer<typeof ControlStatusSchema>;
export const ControlStatus = ControlStatusSchema.enum;

export const CONTROL_STATUSES: readonly ControlStatus[] = ControlStatusSchema.options;

/**
 * Risk level of a score: a higher percentage is a lower risk. `UNKNOWN` means
 * no control counts toward the score yet.
 */
export const ComplianceScoreLevelSchema = z.enum([
  "UNKNOWN",
  "CRITICAL",
  "HIGH",
  "MEDIUM",
  "LOW",
  "MINIMAL",
]);
export type ComplianceScoreLevel = z.infer<typeof ComplianceScoreLevelSchema>;
export const ComplianceScoreLevel = ComplianceScoreLevelSchema.enum;

/** The four themes of Annex A, in the standard's order. */
export const ComplianceRequirementThemeSchema = z.enum([
  "ORGANIZATIONAL",
  "PEOPLE",
  "PHYSICAL",
  "TECHNOLOGICAL",
]);
export type ComplianceRequirementTheme = z.infer<typeof ComplianceRequirementThemeSchema>;
export const ComplianceRequirementTheme = ComplianceRequirementThemeSchema.enum;

/**
 * Implementation status of a requirement, the four values of an ISO
 * Statement of Applicability. Derived on every read from the outcomes of its
 * linked controls; never stored. A requirement without a counting control is
 * `NOT_IMPLEMENTED`.
 */
export const ComplianceRequirementStatusSchema = z.enum([
  "IMPLEMENTED",
  "PARTIALLY_IMPLEMENTED",
  "NOT_IMPLEMENTED",
  "NOT_APPLICABLE",
]);
export type ComplianceRequirementStatus = z.infer<typeof ComplianceRequirementStatusSchema>;
export const ComplianceRequirementStatus = ComplianceRequirementStatusSchema.enum;

/**
 * Server sort keys of the requirement list. The server compares codes in
 * natural order, so `code` is the standard's order (A.5.2 before A.5.10).
 */
export const RequirementSortBySchema = z.enum(["code", "title"]);
export type RequirementSortBy = z.infer<typeof RequirementSortBySchema>;
export const RequirementSortBy = RequirementSortBySchema.enum;
export const REQUIREMENT_SORT_BY: readonly RequirementSortBy[] = RequirementSortBySchema.options;

export const SortDirectionSchema = z.enum(["asc", "desc"]);
export type SortDirection = z.infer<typeof SortDirectionSchema>;
export const SortDirection = SortDirectionSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────

/**
 * The version of the control copy a write is based on. The server refuses a
 * write whose version is not the stored one, so a save never overwrites a
 * change the user has not seen.
 */
const controlVersionSchema = z.number().int().min(0);

/**
 * Body of create. A missing outcome is `TODO`; a missing status is derived
 * from the outcome.
 */
export const controlCreateRequestSchema = z.object({
  name: z.string().min(1).max(CONTROL_NAME_MAX_LENGTH),
  description: z.string().max(CONTROL_TEXT_MAX_LENGTH).nullable().optional(),
  expected: z.string().min(1).max(CONTROL_TEXT_MAX_LENGTH),
  weight: z.number().int().min(CONTROL_WEIGHT_MIN).max(CONTROL_WEIGHT_MAX),
  category: ControlCategorySchema.nullable().optional(),
  outcome: ControlOutcomeSchema.nullable().optional(),
  status: ControlStatusSchema.nullable().optional(),
});

/** The server takes at most this many requirement links in one control update. */
export const CONTROL_REQUIREMENT_IDS_MAX = 200;

/**
 * Body of the full edit. A missing outcome keeps the stored one; a missing
 * status is derived from a changed outcome, or kept. `requirementIds` is the
 * control's full set of links over every framework, not a delta: the server
 * unlinks every id left out, so an edit that does not touch links sends the
 * set it read back unchanged.
 */
export const controlUpdateRequestSchema = controlCreateRequestSchema.extend({
  requirementIds: z.array(z.string()).max(CONTROL_REQUIREMENT_IDS_MAX),
  version: controlVersionSchema,
});

export const controlOutcomeUpdateRequestSchema = z.object({
  outcome: ControlOutcomeSchema,
  version: controlVersionSchema,
});

export const controlStatusUpdateRequestSchema = z.object({
  status: ControlStatusSchema,
  version: controlVersionSchema,
});

/** Query of the control list; no status lists every control. */
export const controlListParamsSchema = z.object({
  status: ControlStatusSchema.optional(),
});

/** Query of the framework list; `key` is an exact match, case ignored. */
export const frameworkListParamsSchema = z.object({
  key: z.string().optional(),
});

/**
 * Query of the requirement list, which is not paged. `search` matches the key,
 * code, title or description in part, case ignored; `applicable` keeps only
 * the applicable or the excluded rows.
 */
export const requirementListParamsSchema = z.object({
  frameworkKey: z.string(),
  search: z.string().optional(),
  applicable: z.boolean().optional(),
  sortBy: RequirementSortBySchema,
  sortDirection: SortDirectionSchema,
});

/**
 * Body of the applicability write. The server strips the justification,
 * reads a blank one as none, and requires one when `applicable` is false.
 */
export const applicabilityUpdateRequestSchema = z.object({
  applicable: z.boolean(),
  justification: z.string().max(JUSTIFICATION_MAX_LENGTH).nullable(),
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * The applicability form with translated messages; `t` is the `compliance`
 * translator. Excluding a requirement needs a justification; the reason for
 * including one is optional.
 */
export const createApplicabilityFormSchema = (t: (key: string) => string) =>
  z
    .object({
      applicable: z.enum(["yes", "no"]),
      justification: z
        .string()
        .trim()
        .max(JUSTIFICATION_MAX_LENGTH, t("soa.errors.justificationTooLong")),
    })
    .refine((values) => values.applicable === "yes" || values.justification.length > 0, {
      path: ["justification"],
      message: t("soa.errors.justificationRequired"),
    });

/**
 * Builds the create and edit form schema with translated messages. `t` is the
 * `compliance` translator. Weight comes from a number input as a string, so
 * it is coerced; an empty category is `null`.
 */
export const createControlFormSchema = (t: (key: string) => string) =>
  z.object({
    name: z
      .string()
      .trim()
      .min(1, t("errors.nameRequired"))
      .max(CONTROL_NAME_MAX_LENGTH, t("errors.nameTooLong")),
    description: z.string().trim().max(CONTROL_TEXT_MAX_LENGTH, t("errors.descriptionTooLong")),
    expected: z
      .string()
      .trim()
      .min(1, t("errors.expectedRequired"))
      .max(CONTROL_TEXT_MAX_LENGTH, t("errors.expectedTooLong")),
    weight: z.coerce
      .number<string | number>(t("errors.weightRange"))
      .int(t("errors.weightRange"))
      .min(CONTROL_WEIGHT_MIN, t("errors.weightRange"))
      .max(CONTROL_WEIGHT_MAX, t("errors.weightRange")),
    category: ControlCategorySchema.nullable(),
    outcome: ControlOutcomeSchema,
    status: ControlStatusSchema,
  });

// ── Response Schemas ────────────────────────────────────────────────

/**
 * A row of the control register. `key` (such as `KCTL-23`) and `number` are
 * handed out by the server on create and never change; no request carries
 * them. A row has no version and no requirement links: a write first reads
 * the control's detail.
 */
export const controlListResponseSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number().int(),
  name: z.string(),
  description: z.string().nullable(),
  expected: z.string(),
  weight: z.number(),
  category: ControlCategorySchema.nullable(),
  outcome: ControlOutcomeSchema,
  status: ControlStatusSchema,
  updatedAt: instantSchema,
});

/**
 * One control with what a write needs, answered by the control read and by
 * every control write. `requirementIds` holds every requirement the control
 * serves, of every framework, sorted, and is empty rather than null.
 */
export const controlDetailResponseSchema = controlListResponseSchema.extend({
  requirementIds: z.array(z.string()),
  /** Goes up by one on every change of the control, its requirement links included. */
  version: z.number().int(),
});

/**
 * The organization's current score. Before the first scoring change it is
 * `0`, `UNKNOWN`, an empty breakdown, no scorable control and a null
 * `lastCalculatedAt`. The breakdown is keyed by category name and holds only
 * categories with at least one scorable control.
 */
export const complianceScoreResponseSchema = z.object({
  scorePercentage: z.number(),
  scoreLevel: ComplianceScoreLevelSchema,
  breakdownByCategory: z.partialRecord(ControlCategorySchema, z.number()),
  scorableControlCount: z.number(),
  lastCalculatedAt: instantSchema.nullable(),
});

/**
 * One business day of the trend, oldest first. The first point carries the
 * score held before the window, the last one is today; `UNKNOWN` days are
 * left out, so the list can be shorter than the window or empty.
 */
export const complianceScoreTrendPointResponseSchema = z.object({
  date: dateOnlySchema,
  scorePercentage: z.number(),
  scoreLevel: ComplianceScoreLevelSchema,
});

/**
 * Readiness of a framework:
 * `(2·IMPLEMENTED + PARTIALLY_IMPLEMENTED) / (2·applicable)` as a whole
 * percentage, 0 when nothing is applicable. Not applicable requirements count
 * on neither side; `NOT_IMPLEMENTED` counts in the denominator only. One
 * count per status.
 */
export const readinessResponseSchema = z.object({
  requirementCount: z.number().int(),
  applicableCount: z.number().int(),
  notApplicableCount: z.number().int(),
  implementedCount: z.number().int(),
  partiallyImplementedCount: z.number().int(),
  notImplementedCount: z.number().int(),
  readinessPercentage: z.number().int(),
});

export const frameworkListResponseSchema = z.object({
  id: z.string(),
  key: z.string(),
  name: z.string(),
  version: z.string(),
  publisher: z.string(),
  description: z.string().nullable(),
  readiness: readinessResponseSchema,
});

/** A control linked to a requirement, as the requirement row shows it. */
export const requirementControlResponseSchema = z.object({
  id: z.string(),
  key: z.string(),
  name: z.string(),
  outcome: ControlOutcomeSchema,
});

/**
 * One row of the Statement of Applicability. Without an applicability
 * decision the requirement is applicable, with no justification and null
 * `applicabilityUpdated*` fields; the user fields are also null once the
 * user who decided is deleted. `theme` is null for a framework without
 * themes. Titles are ISO's short English titles.
 */
export const requirementListResponseSchema = z.object({
  id: z.string(),
  key: z.string(),
  frameworkKey: z.string(),
  code: z.string(),
  title: z.string(),
  /** What the requirement asks, in our own words, never ISO's text. */
  description: z.string(),
  /** What meeting it looks like in practice, in our own words. */
  guidance: z.string(),
  theme: ComplianceRequirementThemeSchema.nullable(),
  applicable: z.boolean(),
  justification: z.string().nullable(),
  applicabilityUpdatedAt: instantSchema.nullable(),
  applicabilityUpdatedById: z.string().nullable(),
  applicabilityUpdatedByFirstName: z.string().nullable(),
  applicabilityUpdatedByLastName: z.string().nullable(),
  status: ComplianceRequirementStatusSchema,
  controls: z.array(requirementControlResponseSchema),
});

/**
 * One requirement as the applicability write answers it: the same fields as
 * a list row, so the table replaces the row in place.
 */
export const requirementDetailResponseSchema = requirementListResponseSchema;

// ── Inferred Types ──────────────────────────────────────────────────

export type ControlCreateRequest = z.infer<typeof controlCreateRequestSchema>;
export type ControlUpdateRequest = z.infer<typeof controlUpdateRequestSchema>;
export type ControlOutcomeUpdateRequest = z.infer<typeof controlOutcomeUpdateRequestSchema>;
export type ControlStatusUpdateRequest = z.infer<typeof controlStatusUpdateRequestSchema>;
export type ControlListParams = z.infer<typeof controlListParamsSchema>;
/** What the form fields hold: number inputs may still be strings. */
export type ControlFormInput = z.input<ReturnType<typeof createControlFormSchema>>;
/** What the form submits after validation. */
export type ControlFormValues = z.output<ReturnType<typeof createControlFormSchema>>;
export type ControlListResponse = z.infer<typeof controlListResponseSchema>;
export type ControlDetailResponse = z.infer<typeof controlDetailResponseSchema>;
export type ComplianceScoreResponse = z.infer<typeof complianceScoreResponseSchema>;
export type ComplianceScoreTrendPointResponse = z.infer<typeof complianceScoreTrendPointResponseSchema>;
export type ReadinessResponse = z.infer<typeof readinessResponseSchema>;
export type FrameworkListResponse = z.infer<typeof frameworkListResponseSchema>;
export type RequirementListResponse = z.infer<typeof requirementListResponseSchema>;
export type RequirementDetailResponse = z.infer<typeof requirementDetailResponseSchema>;
export type FrameworkListParams = z.infer<typeof frameworkListParamsSchema>;
export type RequirementListParams = z.infer<typeof requirementListParamsSchema>;
export type ApplicabilityUpdateRequest = z.infer<typeof applicabilityUpdateRequestSchema>;
export type ApplicabilityFormInput = z.input<ReturnType<typeof createApplicabilityFormSchema>>;
export type ApplicabilityFormValues = z.output<ReturnType<typeof createApplicabilityFormSchema>>;
