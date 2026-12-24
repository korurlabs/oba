import { z } from "zod";
import { dateOnlySchema, instantSchema } from "@oba/shared/lib/date-schemas";
import { addMonthsToDateOnly, todayDateOnly } from "@oba/shared/lib/date-only";
import { MemberPositionSchema } from "@oba/shared/features/organizations/schemas";
import type {
  VulnerabilitySeverity,
  VulnerabilityStatus,
} from "@/features/vulnerabilities/schemas";
import { pullRequestIdFromInput } from "../lib/evidence-source";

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
  /** A linked asset is not an asset of the organization (422). */
  assetNotFound: "KAZ_VAL_072",
  /** A linked asset is a discovered find that is not in the inventory (422). */
  assetNotInInventory: "KAZ_VAL_080",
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

/** Refusals of an asset write that the client names in its own words. */
export const ASSET_ERROR_CODES = {
  /** The asset is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_027",
  /** Risks link to the asset, so it cannot be deleted (409). */
  hasRisks: "KAZ_STA_026",
  /** A retired asset without a reason, or an active one with a reason (422). */
  retirementInconsistent: "KAZ_VAL_073",
  /** The owner is not a person who is an active member of the organization (422). */
  ownerNotMember: "KAZ_VAL_105",
  /** The supplier is not a supplier relation of the organization in Otak (422). */
  supplierNotSupplier: "KAZ_VAL_110",
  /** Someone changed the asset after this copy was read (409); nothing was written. */
  stale: "KAZ_STA_032",
  /** The member is not an organization admin (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
} as const;

/** Refusals of a discovery review that the client names in its own words. */
export const ASSET_REVIEW_ERROR_CODES = {
  /** An asset changed after the list was read (409); nothing was written. */
  stale: "KAZ_STA_032",
  /** Risks link to an asset being linked, ignored or set back to new (409). */
  hasRisks: "KAZ_STA_028",
  /** An asset is not a discovered asset of the organization (404). */
  notDiscovered: "KAZ_NOT_029",
  /** The parent is gone, or belongs to another organization (404). */
  parentNotFound: "KAZ_NOT_027",
  /** In scope without an owner or all three levels (422). */
  incomplete: "KAZ_VAL_077",
  /** The owner is not a person who is an active member of the organization (422). */
  ownerNotMember: "KAZ_VAL_105",
  /** The parent is not keyed, active and unlinked, or is one of the assets (422). */
  parentInvalid: "KAZ_VAL_078",
  /** Ignored without a reason (422). */
  reasonRequired: "KAZ_VAL_079",
  /** The member is not an organization admin (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
} as const;

/** Refusals of a manual discovery sync that the client names in its own words. */
export const DISCOVERY_SYNC_ERROR_CODES = {
  /** Every source is already running (409). */
  running: "KAZ_STA_029",
  /**
   * Every source finished a run a few minutes ago (429). Only the
   * `Retry-After` header says how long to wait; the body has no values.
   */
  cooldown: "GEN_API_004",
  /** The member is not an organization admin (403). */
  notAllowed: "ORG_SEC_003",
} as const;

/** Refusals of a risk write that the client names in its own words. */
export const RISK_ERROR_CODES = {
  /** The risk is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_026",
  /** Acceptance without a justification (422). */
  justificationRequired: "KAZ_VAL_070",
  /** A linked vulnerability is not a live vulnerability of the organization (422). */
  vulnerabilityNotFound: "KAZ_VAL_071",
  /** A linked asset is not an asset of the organization (422). */
  assetNotFound: "KAZ_VAL_072",
  /** A linked asset is a discovered find that is not in the inventory (422). */
  assetNotInInventory: "KAZ_VAL_080",
  /** A linked control is not a control of the organization (422). */
  controlNotFound: "KAZ_VAL_076",
  /** A review dated after today on the business calendar (422). */
  reviewDateInFuture: "KAZ_VAL_097",
  /** A next review not after the review day, or more than 24 months after it (422). */
  nextReviewOutOfRange: "KAZ_VAL_098",
  /** A reviewer is not an active member of the organization (422). */
  reviewerNotMember: "KAZ_VAL_099",
  /** The owner is not an active member of the organization (422). */
  ownerNotMember: "KAZ_VAL_100",
  /** The owner holds the internal auditor position (422). */
  ownerInternalAuditor: "KAZ_VAL_102",
  /** A recorded review claims an approval or an acceptance, which only the risk owner gives (422). */
  reviewOutcomeReserved: "KAZ_VAL_109",
  /** The member approving the risk is not its owner (403). */
  notOwner: "KAZ_SEC_015",
  /** Someone changed the risk after this copy was read (409); nothing was written. */
  stale: "KAZ_STA_033",
  /** The member is not an organization admin (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
} as const;

/** Refusals of a policy write that the client names in its own words. */
export const POLICY_ERROR_CODES = {
  /** The policy is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_030",
  /** A linked control is not a control of the organization (422). */
  controlNotFound: "KAZ_VAL_076",
  /** Someone changed the policy after this copy was read (409); nothing was written. */
  stale: "KAZ_STA_035",
  /** The owner is not a person who is an active member of the organization (422). */
  ownerNotMember: "KAZ_VAL_111",
  /** The member is not an organization admin (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
} as const;

/** Refusals of an evidence write that the client names in its own words. */
export const EVIDENCE_ERROR_CODES = {
  /** The evidence is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_028",
  /** The source does not match the type, or is not of the organization (422). */
  sourceInvalid: "KAZ_VAL_074",
  /** Valid until lies before the collection date (422). */
  validityInvalid: "KAZ_VAL_075",
  /** A linked control is not a control of the organization (422). */
  controlNotFound: "KAZ_VAL_076",
  /**
   * A drill evidence cites a ticket that is not a drill ticket the member can
   * see in this organization (422). Missing, hidden and other ticket types
   * get the same answer, so a hidden ticket does not leak.
   */
  drillTicketInvalid: "KAZ_VAL_087",
  /**
   * A ticket evidence cites a drill ticket (422): a drill is proven by a drill
   * evidence, which ties it to the control the drill exercises.
   */
  ticketIsDrill: "KAZ_VAL_091",
  /**
   * The controls of a drill evidence leave out the control the drill ticket
   * exercises (422). `errorValues.controlId` names that control.
   */
  drillControlMissing: "KAZ_VAL_092",
  /** Someone changed the evidence after this copy was read (409); nothing was written. */
  stale: "KAZ_STA_034",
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

/** The server takes at most this many asset links in one control update. */
export const CONTROL_ASSET_IDS_MAX = 200;

/**
 * Body of the full edit. A missing outcome keeps the stored one; a missing
 * status is derived from a changed outcome, or kept. `requirementIds` (over
 * every framework) and `assetIds` are the control's full sets of links, not
 * deltas: the server unlinks every id left out, so an edit that does not
 * touch links sends the sets it read back unchanged.
 */
export const controlUpdateRequestSchema = controlCreateRequestSchema.extend({
  requirementIds: z.array(z.string()).max(CONTROL_REQUIREMENT_IDS_MAX),
  assetIds: z.array(z.string()).max(CONTROL_ASSET_IDS_MAX),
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

/**
 * Query of the control list; no status lists every control. `key` is an
 * exact match, case ignored, so it finds at most one control.
 */
export const controlListParamsSchema = z.object({
  status: ControlStatusSchema.optional(),
  key: z.string().optional(),
});

/** Query of the framework list; `key` is an exact match, case ignored. */
export const frameworkListParamsSchema = z.object({
  key: z.string().optional(),
});

/**
 * Query of the requirement list, which is not paged. `key` (the framework
 * key, a slash and the code) is an exact match, case ignored; `search`
 * matches the key, code, title or description in part, case ignored;
 * `applicable` keeps only the applicable or the excluded rows.
 */
export const requirementListParamsSchema = z.object({
  frameworkKey: z.string(),
  key: z.string().optional(),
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
  /** The assets the control protects, sorted, empty rather than null. */
  assetIds: z.array(z.string()),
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
export type ComplianceScoreTrendPointResponse = z.infer<
  typeof complianceScoreTrendPointResponseSchema
>;
export type ReadinessResponse = z.infer<typeof readinessResponseSchema>;
export type FrameworkListResponse = z.infer<typeof frameworkListResponseSchema>;
export type RequirementListResponse = z.infer<typeof requirementListResponseSchema>;
export type RequirementDetailResponse = z.infer<typeof requirementDetailResponseSchema>;
export type FrameworkListParams = z.infer<typeof frameworkListParamsSchema>;
export type RequirementListParams = z.infer<typeof requirementListParamsSchema>;
export type ApplicabilityUpdateRequest = z.infer<typeof applicabilityUpdateRequestSchema>;
export type ApplicabilityFormInput = z.input<ReturnType<typeof createApplicabilityFormSchema>>;
export type ApplicabilityFormValues = z.output<ReturnType<typeof createApplicabilityFormSchema>>;

// ══ Risk level ═════════════════════════════════════════════════════

/** Level of a score, lowest first: 1–5 low, 6–10 medium, 11–15 high, 16–25 critical. */
export const RiskLevelSchema = z.enum(["LOW", "MEDIUM", "HIGH", "CRITICAL"]);
export type RiskLevel = z.infer<typeof RiskLevelSchema>;
export const RiskLevel = RiskLevelSchema.enum;
export const RISK_LEVELS: readonly RiskLevel[] = RiskLevelSchema.options;

// ── Limits of the register list filters (mirror the query requests) ──

export const REGISTER_SEARCH_MAX_LENGTH = 255;
export const REGISTER_KEY_MAX_LENGTH = 32;

// ══ Assets ═════════════════════════════════════════════════════════

// ── Limits (mirror the asset request on the server) ──────────────────

export const ASSET_NAME_MAX_LENGTH = 255;
export const ASSET_LOCATION_MAX_LENGTH = 500;
export const ASSET_DESCRIPTION_MAX_LENGTH = 20000;
export const ASSET_RETIREMENT_REASON_MAX_LENGTH = 2000;

// ── Enum Schemas ────────────────────────────────────────────────────

/** What kind of thing an asset is, in the server's order; software and services lead. */
export const AssetCategorySchema = z.enum([
  "SOFTWARE",
  "THIRD_PARTY_SERVICE",
  "INFORMATION",
  "INFRASTRUCTURE",
  "ACCOUNT",
  "HARDWARE",
  "PHYSICAL",
]);
export type AssetCategory = z.infer<typeof AssetCategorySchema>;
export const AssetCategory = AssetCategorySchema.enum;
export const ASSET_CATEGORIES: readonly AssetCategory[] = AssetCategorySchema.options;

/**
 * The damage when confidentiality, integrity or availability is lost, lowest
 * first: low is a nuisance, medium a noticeable loss the organization can
 * absorb, high direct harm to customers or compliance. Criticality uses the
 * same scale.
 */
export const CiaLevelSchema = z.enum(["LOW", "MEDIUM", "HIGH"]);
export type CiaLevel = z.infer<typeof CiaLevelSchema>;
export const CiaLevel = CiaLevelSchema.enum;
export const CIA_LEVELS: readonly CiaLevel[] = CiaLevelSchema.options;

/** A retired asset stays listed with the reason it left the inventory. */
export const AssetStatusSchema = z.enum(["ACTIVE", "RETIRED"]);
export type AssetStatus = z.infer<typeof AssetStatusSchema>;
export const AssetStatus = AssetStatusSchema.enum;
export const ASSET_STATUSES: readonly AssetStatus[] = AssetStatusSchema.options;

/**
 * Where an asset comes from: added by hand, found in Azure or GitHub, or a
 * device enrolled in Ulak.
 */
export const AssetSourceSchema = z.enum(["MANUAL", "AZURE", "GITHUB", "ULAK"]);
export type AssetSource = z.infer<typeof AssetSourceSchema>;
export const AssetSource = AssetSourceSchema.enum;
export const ASSET_SOURCES: readonly AssetSource[] = AssetSourceSchema.options;

/**
 * The review state of a discovered asset: new, in the inventory, part of
 * another asset, or outside the ISMS scope. A manual asset has none.
 */
export const AssetDiscoveryStatusSchema = z.enum(["NEW", "IN_SCOPE", "LINKED", "IGNORED"]);
export type AssetDiscoveryStatus = z.infer<typeof AssetDiscoveryStatusSchema>;
export const AssetDiscoveryStatus = AssetDiscoveryStatusSchema.enum;
export const ASSET_DISCOVERY_STATUSES: readonly AssetDiscoveryStatus[] =
  AssetDiscoveryStatusSchema.options;

/** The provider resource a discovered asset stands for. */
export const AssetResourceTypeSchema = z.enum([
  "AZURE_SUBSCRIPTION",
  "AZURE_AKS_CLUSTER",
  "AZURE_CONTAINER_REGISTRY",
  "AZURE_KEY_VAULT",
  "AZURE_POSTGRESQL_SERVER",
  "AZURE_STORAGE_ACCOUNT",
  "GITHUB_ORGANIZATION",
  "GITHUB_REPOSITORY",
  "ULAK_DEVICE",
]);
export type AssetResourceType = z.infer<typeof AssetResourceTypeSchema>;
export const AssetResourceType = AssetResourceTypeSchema.enum;
export const ASSET_RESOURCE_TYPES: readonly AssetResourceType[] = AssetResourceTypeSchema.options;

/** Server sort keys of the asset list; `key` sorts by the number behind it. */
export const AssetSortBySchema = z.enum([
  "key",
  "name",
  "category",
  "status",
  "updatedAt",
  "source",
  "discoveryStatus",
  "resourceType",
  "firstSeenAt",
  "lastSeenAt",
]);
export type AssetSortBy = z.infer<typeof AssetSortBySchema>;
export const AssetSortBy = AssetSortBySchema.enum;
export const ASSET_SORT_BY: readonly AssetSortBy[] = AssetSortBySchema.options;

/**
 * The two lists of the Assets page: the inventory (assets added by hand and
 * finds taken into scope) and the finds discovery brought, to review.
 */
export const AssetTabSchema = z.enum(["inventory", "new"]);
export type AssetTab = z.infer<typeof AssetTabSchema>;
export const AssetTab = AssetTabSchema.enum;
export const ASSET_TABS: readonly AssetTab[] = AssetTabSchema.options;

/** Rows per page of the asset list; the server accepts 1 to 50. */
export const ASSET_PAGE_SIZE_MAX = 50;
export const ASSET_PAGE_SIZE_OPTIONS = [10, 25, ASSET_PAGE_SIZE_MAX];
export const ASSET_PAGE_SIZE_DEFAULT = 25;

// ── Request Schemas ─────────────────────────────────────────────────

/**
 * Query of the asset list, the one register list the server pages, since
 * discovered finds can run into the hundreds. `page` is 1-based; `key` is an
 * exact match; `search` matches part of the key, the name, the provider's
 * resource name or the external id, case ignored.
 */
export const assetListParamsSchema = z.object({
  page: z.number().int().min(1),
  amount: z.number().int().min(1).max(ASSET_PAGE_SIZE_MAX),
  search: z.string().max(REGISTER_SEARCH_MAX_LENGTH).optional(),
  key: z.string().max(REGISTER_KEY_MAX_LENGTH).optional(),
  category: AssetCategorySchema.optional(),
  status: AssetStatusSchema.optional(),
  source: AssetSourceSchema.optional(),
  discoveryStatus: AssetDiscoveryStatusSchema.optional(),
  resourceType: AssetResourceTypeSchema.optional(),
  /** True keeps the inventory alone: manual assets and finds taken into scope. */
  inventory: z.boolean().optional(),
  /** The parts of one asset: the finds linked to it. */
  partOfAssetId: z.string().optional(),
  /** True keeps the finds their source no longer returns, false every other asset. */
  missing: z.boolean().optional(),
  /** Keeps the assets this member owns. */
  ownerId: z.string().optional(),
  sortBy: AssetSortBySchema,
  sortDirection: SortDirectionSchema,
});

/**
 * The version of the register item copy a write is based on. The server
 * refuses a write without one, or with one that is not the stored version,
 * so a save never overwrites a change the user has not seen. It may be 0, so
 * a caller never drops it as a falsy value.
 */
const registerVersionSchema = z.number().int().min(0);

/**
 * Body of create. The server hands out the key and starts the asset at
 * version 0; a missing status means active.
 */
export const assetCreateRequestSchema = z.object({
  name: z.string().min(1).max(ASSET_NAME_MAX_LENGTH),
  category: AssetCategorySchema,
  /** A person who is an active member of the organization, who answers for the asset. */
  ownerId: z.guid(),
  /**
   * A supplier relation of the organization in Otak, or null for none. The
   * edit replaces every field, so it always sends the supplier it keeps.
   */
  supplierId: z.guid().nullable(),
  location: z.string().max(ASSET_LOCATION_MAX_LENGTH).nullable(),
  confidentiality: CiaLevelSchema,
  integrity: CiaLevelSchema,
  availability: CiaLevelSchema,
  description: z.string().max(ASSET_DESCRIPTION_MAX_LENGTH).nullable(),
  status: AssetStatusSchema.nullable(),
  retirementReason: z.string().max(ASSET_RETIREMENT_REASON_MAX_LENGTH).nullable(),
});

/** Body of the full edit; a missing status keeps the current one. */
export const assetUpdateRequestSchema = assetCreateRequestSchema.extend({
  version: registerVersionSchema,
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * The asset form with translated messages; `t` is the `compliance`
 * translator. A retired asset needs the reason it was retired.
 */
export const createAssetFormSchema = (t: (key: string) => string) =>
  z
    .object({
      name: z
        .string()
        .trim()
        .min(1, t("assets.errors.nameRequired"))
        .max(ASSET_NAME_MAX_LENGTH, t("assets.errors.tooLong")),
      category: AssetCategorySchema,
      ownerId: z.string().min(1, t("assets.errors.ownerRequired")),
      /** The Otak supplier; "" means none. */
      supplierId: z.string(),
      location: z.string().trim().max(ASSET_LOCATION_MAX_LENGTH, t("assets.errors.tooLong")),
      confidentiality: CiaLevelSchema,
      integrity: CiaLevelSchema,
      availability: CiaLevelSchema,
      description: z.string().trim().max(ASSET_DESCRIPTION_MAX_LENGTH, t("assets.errors.tooLong")),
      status: AssetStatusSchema,
      retirementReason: z
        .string()
        .trim()
        .max(ASSET_RETIREMENT_REASON_MAX_LENGTH, t("assets.errors.tooLong")),
    })
    .refine(
      (values) => values.status !== AssetStatus.RETIRED || values.retirementReason.length > 0,
      { path: ["retirementReason"], message: t("assets.errors.retirementReasonRequired") }
    );

// ── Response Schemas ────────────────────────────────────────────────

/** A control linked to an asset, risk or evidence item, with its outcome. */
export const linkedControlSchema = z.object({
  id: z.string(),
  key: z.string(),
  name: z.string(),
  outcome: ControlOutcomeSchema,
});

/** Who last saved a register item and when it was created and saved. */
const registerAuditFields = {
  updatedById: z.string().nullable(),
  updatedByFirstName: z.string().nullable(),
  updatedByLastName: z.string().nullable(),
  createdAt: instantSchema,
  updatedAt: instantSchema,
};

/** A risk on an asset, as the asset shows it. */
export const assetRiskSchema = z.object({
  id: z.string(),
  key: z.string(),
  title: z.string(),
  level: RiskLevelSchema,
});

/** The asset a linked find is part of, as embedded in the find. */
export const assetPartOfSchema = z.object({
  id: z.string(),
  key: z.string().nullable(),
  name: z.string(),
  criticality: CiaLevelSchema.nullable(),
});

/** The member who answers for an asset. */
export const assetOwnerSchema = z.object({
  id: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
});

/** The Otak supplier that provides an asset, by its current name in Otak. */
export const assetSupplierSchema = z.object({
  id: z.string(),
  name: z.string(),
});

/**
 * An asset row as the server returns it. `criticality` is derived on every
 * read as the median of confidentiality, integrity and availability. A
 * discovered find that is not in the inventory yet has no key, number, owner
 * or levels; the provider fields are set only on a discovered asset.
 * Unlike the other register rows it carries `version`, because a discovery
 * review sends it back per asset.
 */
export const assetListResponseSchema = z.object({
  id: z.string(),
  key: z.string().nullable(),
  number: z.number().int().nullable(),
  name: z.string(),
  category: AssetCategorySchema,
  owner: assetOwnerSchema.nullable(),
  /** The owner's positions in the organization, such as CISO, in enum order; empty when unset or unowned. */
  ownerPositions: z.array(MemberPositionSchema),
  /** The server leaves a null supplier out, so a missing one means none. */
  supplier: assetSupplierSchema.nullable().optional(),
  location: z.string().nullable(),
  confidentiality: CiaLevelSchema.nullable(),
  integrity: CiaLevelSchema.nullable(),
  availability: CiaLevelSchema.nullable(),
  criticality: CiaLevelSchema.nullable(),
  description: z.string().nullable(),
  status: AssetStatusSchema,
  retirementReason: z.string().nullable(),
  risks: z.array(assetRiskSchema),
  /** The controls that protect the asset, by control number. */
  controls: z.array(linkedControlSchema),
  source: AssetSourceSchema,
  discoveryStatus: AssetDiscoveryStatusSchema.nullable(),
  resourceType: AssetResourceTypeSchema.nullable(),
  externalId: z.string().nullable(),
  resourceName: z.string().nullable(),
  subscriptionId: z.string().nullable(),
  resourceGroup: z.string().nullable(),
  region: z.string().nullable(),
  tags: z.record(z.string(), z.string()).nullable(),
  detail: z.string().nullable(),
  firstSeenAt: instantSchema.nullable(),
  lastSeenAt: instantSchema.nullable(),
  /** The inventory asset a linked find is part of; null unless linked. */
  partOf: assetPartOfSchema.nullable(),
  /** True for a find the last complete read of its source no longer returned. */
  missing: z.boolean(),
  /** How many linked finds are part of the asset, and how many of them are missing. */
  partCount: z.number().int(),
  missingPartCount: z.number().int(),
  reviewNote: z.string().nullable(),
  reviewedAt: instantSchema.nullable(),
  reviewedById: z.string().nullable(),
  reviewedByFirstName: z.string().nullable(),
  reviewedByLastName: z.string().nullable(),
  /** The version to send with the next write of the asset. */
  version: z.number().int(),
  ...registerAuditFields,
});

/** One asset as read by id, created or saved; the same fields as the row. */
export const assetDetailResponseSchema = assetListResponseSchema;

// ── Inferred Types ──────────────────────────────────────────────────

export type AssetListParams = z.infer<typeof assetListParamsSchema>;
export type AssetCreateRequest = z.infer<typeof assetCreateRequestSchema>;
export type AssetUpdateRequest = z.infer<typeof assetUpdateRequestSchema>;
export type AssetFormInput = z.input<ReturnType<typeof createAssetFormSchema>>;
export type AssetFormValues = z.output<ReturnType<typeof createAssetFormSchema>>;
export type AssetOwner = z.infer<typeof assetOwnerSchema>;
export type AssetSupplier = z.infer<typeof assetSupplierSchema>;
export type AssetRisk = z.infer<typeof assetRiskSchema>;
export type AssetPartOf = z.infer<typeof assetPartOfSchema>;
export type AssetListResponse = z.infer<typeof assetListResponseSchema>;
export type AssetDetailResponse = z.infer<typeof assetDetailResponseSchema>;

// ══ Discovery ══════════════════════════════════════════════════════

// ── Limits (mirror the review request on the server) ─────────────────

/** The server reviews 1 to 200 assets at once. */
export const ASSET_REVIEW_MAX = 200;
export const ASSET_REVIEW_NOTE_MAX_LENGTH = 1000;

// ── Request Schemas ─────────────────────────────────────────────────

/**
 * One asset of a review with the version of the row it was selected from,
 * so an asset someone changed in between refuses the whole review.
 */
export const assetReviewItemSchema = z.object({
  assetId: z.string(),
  version: registerVersionSchema,
});

/**
 * Body of the bulk review. In scope takes the owner and levels for
 * every selected asset (null keeps an asset's own); linked takes the parent;
 * ignored takes the reason; new undoes a review.
 */
export const assetReviewRequestSchema = z.object({
  assets: z.array(assetReviewItemSchema).min(1).max(ASSET_REVIEW_MAX),
  discoveryStatus: AssetDiscoveryStatusSchema,
  /** The user id of the owner, an active member of the organization. */
  ownerId: z.string().nullable(),
  confidentiality: CiaLevelSchema.nullable(),
  integrity: CiaLevelSchema.nullable(),
  availability: CiaLevelSchema.nullable(),
  partOfAssetId: z.string().nullable(),
  reviewNote: z.string().max(ASSET_REVIEW_NOTE_MAX_LENGTH).nullable(),
});

// ── Form Schema ─────────────────────────────────────────────────────

/** A level of the review form; empty keeps the level each asset already has. */
const reviewLevelFieldSchema = z.union([CiaLevelSchema, z.literal("")]);

/**
 * The review form with translated messages; `t` is the `compliance`
 * translator. `levelsRequired` is true when a selected asset lacks an owner
 * or a level, since the server refuses to take such an asset into scope.
 */
export const createAssetReviewFormSchema = (
  t: (key: string) => string,
  options: { levelsRequired: boolean }
) =>
  z
    .object({
      discoveryStatus: AssetDiscoveryStatusSchema,
      ownerId: z.string(),
      confidentiality: reviewLevelFieldSchema,
      integrity: reviewLevelFieldSchema,
      availability: reviewLevelFieldSchema,
      partOfAssetId: z.string(),
      reviewNote: z.string().trim().max(ASSET_REVIEW_NOTE_MAX_LENGTH, t("assets.errors.tooLong")),
    })
    .superRefine((values, ctx) => {
      if (values.discoveryStatus === AssetDiscoveryStatus.IN_SCOPE && options.levelsRequired) {
        if (values.ownerId === "") {
          ctx.addIssue({
            code: "custom",
            path: ["ownerId"],
            message: t("assets.errors.ownerRequired"),
          });
        }
        for (const field of ["confidentiality", "integrity", "availability"] as const) {
          if (values[field] === "") {
            ctx.addIssue({
              code: "custom",
              path: [field],
              message: t("assets.review.errors.levelRequired"),
            });
          }
        }
      }
      if (values.discoveryStatus === AssetDiscoveryStatus.LINKED && values.partOfAssetId === "") {
        ctx.addIssue({
          code: "custom",
          path: ["partOfAssetId"],
          message: t("assets.review.errors.parentRequired"),
        });
      }
      if (values.discoveryStatus === AssetDiscoveryStatus.IGNORED && values.reviewNote === "") {
        ctx.addIssue({
          code: "custom",
          path: ["reviewNote"],
          message: t("assets.review.errors.reasonRequired"),
        });
      }
    });

// ── Response Schemas ────────────────────────────────────────────────

/**
 * The sync state of one discovery source (Azure or GitHub). `lastSucceededAt`
 * is the start of the last complete read; a find not seen since then counts
 * as missing. `lastError` is an error code, null after a success.
 */
export const discoverySourceResponseSchema = z.object({
  source: AssetSourceSchema,
  lastRunAt: instantSchema.nullable(),
  lastSucceededAt: instantSchema.nullable(),
  lastError: z.string().nullable(),
  running: z.boolean(),
  newCount: z.number().int(),
  missingCount: z.number().int(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type AssetReviewItem = z.infer<typeof assetReviewItemSchema>;
export type AssetReviewRequest = z.infer<typeof assetReviewRequestSchema>;
export type AssetReviewFormInput = z.input<ReturnType<typeof createAssetReviewFormSchema>>;
export type AssetReviewFormValues = z.output<ReturnType<typeof createAssetReviewFormSchema>>;
export type DiscoverySourceResponse = z.infer<typeof discoverySourceResponseSchema>;

// ══ Risks ══════════════════════════════════════════════════════════

// ── Limits (mirror the risk request on the server) ───────────────────

export const RISK_TITLE_MAX_LENGTH = 255;
export const RISK_CATEGORY_MAX_LENGTH = 100;
export const RISK_TEXT_MAX_LENGTH = 20000;
export const RISK_JUSTIFICATION_MAX_LENGTH = 2000;
/** Most ids one link list of a risk may hold: assets, controls or vulnerabilities. */
export const RISK_LINKS_MAX = 200;
export const RISK_REVIEW_NOTE_MAX_LENGTH = 2000;
/** The owner's note on an approval, kept in the review history. */
export const RISK_APPROVAL_NOTE_MAX_LENGTH = 2000;
/** Most reviewers one review may name; none means the member who records it. */
export const RISK_REVIEW_REVIEWERS_MAX = 10;
/** The next review lies after the review and at most this many months later. */
export const RISK_REVIEW_INTERVAL_MAX_MONTHS = 24;
/** The next review the dialog proposes: twice a year, unless the meeting decides otherwise. */
export const RISK_REVIEW_INTERVAL_DEFAULT_MONTHS = 6;

/** Likelihood and impact are each rated 1 to 5; their product is the score. */
export const RISK_RATING_MIN = 1;
export const RISK_RATING_MAX = 5;
export const RISK_RATINGS: readonly number[] = Array.from(
  { length: RISK_RATING_MAX - RISK_RATING_MIN + 1 },
  (_, index) => RISK_RATING_MIN + index
);
/** The highest score, likelihood and impact both at their maximum. */
export const RISK_SCORE_MAX = RISK_RATING_MAX * RISK_RATING_MAX;

// ── Enum Schemas ────────────────────────────────────────────────────

/** Reduction is the norm; acceptance is a decision of top management. */
export const RiskTreatmentSchema = z.enum(["REDUCTION", "AVOIDANCE", "TRANSFER", "ACCEPTANCE"]);
export type RiskTreatment = z.infer<typeof RiskTreatmentSchema>;
export const RiskTreatment = RiskTreatmentSchema.enum;
export const RISK_TREATMENTS: readonly RiskTreatment[] = RiskTreatmentSchema.options;

export const RiskStatusSchema = z.enum(["OPEN", "IN_TREATMENT", "CONTROLLED", "ACCEPTED"]);
export type RiskStatus = z.infer<typeof RiskStatusSchema>;
export const RiskStatus = RiskStatusSchema.enum;
export const RISK_STATUSES: readonly RiskStatus[] = RiskStatusSchema.options;

/**
 * `IN_REVIEW` keeps the last approval's date and approvers, or has none, so
 * the approval in force stays visible while the risk is reassessed.
 */
export const RiskApprovalSchema = z.enum(["DRAFT", "IN_REVIEW", "APPROVED"]);
export type RiskApproval = z.infer<typeof RiskApprovalSchema>;
export const RiskApproval = RiskApprovalSchema.enum;
export const RISK_APPROVALS: readonly RiskApproval[] = RiskApprovalSchema.options;

/**
 * What a review decided. `APPROVED` is the risk owner's own approval, which
 * the history also shows for approvals recorded before only the owner could
 * approve, as `RESIDUAL_ACCEPTED` is; a review recorded now is `CHANGED` or
 * `NO_CHANGE` and leaves the risk's approval as it is.
 */
export const RiskReviewOutcomeSchema = z.enum([
  "APPROVED",
  "RESIDUAL_ACCEPTED",
  "CHANGED",
  "NO_CHANGE",
]);
export type RiskReviewOutcome = z.infer<typeof RiskReviewOutcomeSchema>;
export const RiskReviewOutcome = RiskReviewOutcomeSchema.enum;

/**
 * The outcomes a recorded review may have. Only the risk owner approves the
 * treatment plan and accepts the residual risk, through the approval, so the
 * server refuses the other two on a review (`KAZ_VAL_109`).
 */
export const RiskRecordableReviewOutcomeSchema = RiskReviewOutcomeSchema.extract([
  "CHANGED",
  "NO_CHANGE",
]);
export const RISK_RECORDABLE_REVIEW_OUTCOMES: readonly RiskReviewOutcome[] =
  RiskRecordableReviewOutcomeSchema.options;

/** Server sort keys of the risk list; `key` sorts by the number behind it. */
export const RiskSortBySchema = z.enum([
  "key",
  "title",
  "score",
  "likelihood",
  "impact",
  "status",
  "treatment",
  "updatedAt",
  "nextReviewOn",
]);
export type RiskSortBy = z.infer<typeof RiskSortBySchema>;
export const RiskSortBy = RiskSortBySchema.enum;
export const RISK_SORT_BY: readonly RiskSortBy[] = RiskSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** Query of the risk list, which is not paged. `key` and `ownerId` are exact matches. */
export const riskListParamsSchema = z.object({
  search: z.string().max(REGISTER_SEARCH_MAX_LENGTH).optional(),
  key: z.string().max(REGISTER_KEY_MAX_LENGTH).optional(),
  status: RiskStatusSchema.optional(),
  treatment: RiskTreatmentSchema.optional(),
  approval: RiskApprovalSchema.optional(),
  /** Keeps the risks this member owns. */
  ownerId: z.string().optional(),
  assetId: z.string().optional(),
  /** Keeps the risks linked to this control. */
  controlId: z.string().optional(),
  /** Keeps the risks with a linked control that meets this requirement. */
  requirementId: z.string().optional(),
  vulnerabilityId: z.string().optional(),
  /**
   * True keeps the risks whose next review is unset or before today on the
   * business calendar, false the others.
   */
  reviewOverdue: z.boolean().optional(),
  sortBy: RiskSortBySchema,
  sortDirection: SortDirectionSchema,
});

/**
 * Body of create, with the asset links: a risk is a scenario on at least one
 * asset. The request has no key, number, score or approval: a new risk is a
 * draft, and only its owner approves it. Control and vulnerability links are
 * set by the update.
 */
export const riskCreateRequestSchema = z.object({
  title: z.string().min(1).max(RISK_TITLE_MAX_LENGTH),
  category: z.string().max(RISK_CATEGORY_MAX_LENGTH).nullable(),
  description: z.string().max(RISK_TEXT_MAX_LENGTH).nullable(),
  /** An active member of the organization, who answers for the risk. */
  ownerId: z.guid(),
  likelihood: z.number().int().min(RISK_RATING_MIN).max(RISK_RATING_MAX),
  impact: z.number().int().min(RISK_RATING_MIN).max(RISK_RATING_MAX),
  treatment: RiskTreatmentSchema,
  treatmentPlan: z.string().max(RISK_TEXT_MAX_LENGTH).nullable(),
  residualLevel: RiskLevelSchema.nullable(),
  status: RiskStatusSchema,
  acceptanceJustification: z.string().max(RISK_JUSTIFICATION_MAX_LENGTH).nullable(),
  assetIds: z.array(z.string()).min(1).max(RISK_LINKS_MAX),
});

/**
 * Body of the full edit, based on the version of the risk copy it was filled
 * from. Each link list is the full new set, not a delta: the server replaces
 * the stored set with it, so an edit that does not touch a list sends the set
 * it read back unchanged. `controlIds` are the organization's controls that
 * treat the risk; its requirements follow from them and are never sent.
 */
export const riskUpdateRequestSchema = riskCreateRequestSchema.extend({
  controlIds: z.array(z.string()).max(RISK_LINKS_MAX),
  vulnerabilityIds: z.array(z.string()).max(RISK_LINKS_MAX),
  version: registerVersionSchema,
});

/**
 * Body of a review, based on the version of the risk it was recorded on. No
 * reviewers means the member who records it.
 */
export const riskReviewCreateRequestSchema = z.object({
  reviewedOn: dateOnlySchema,
  outcome: RiskRecordableReviewOutcomeSchema,
  note: z.string().min(1).max(RISK_REVIEW_NOTE_MAX_LENGTH),
  reviewerIds: z.array(z.guid()).max(RISK_REVIEW_REVIEWERS_MAX),
  nextReviewOn: dateOnlySchema,
  version: registerVersionSchema,
});

/**
 * Body of the owner's approval, based on the version of the risk the owner
 * read, so a risk changed since is refused (409) rather than approved
 * unseen. The day of the approval and the approver are the server's: today
 * and the caller. A missing note records the server's default note.
 */
export const riskApprovalCreateRequestSchema = z.object({
  nextReviewOn: dateOnlySchema,
  note: z.string().min(1).max(RISK_APPROVAL_NOTE_MAX_LENGTH).optional(),
  version: registerVersionSchema,
});

// ── Form Schema ─────────────────────────────────────────────────────

/** A 1-to-5 rating; the select holds it as text. */
const ratingField = (message: string) =>
  z.coerce
    .number<string | number>(message)
    .int(message)
    .min(RISK_RATING_MIN, message)
    .max(RISK_RATING_MAX, message);

/**
 * The risk form with translated messages; `t` is the `compliance`
 * translator. At least one asset is required. A justification is required
 * only for acceptance. The owner is not one of `internalAuditorIds`, the
 * members who hold the internal auditor position: an auditor stays
 * independent of the risks the audit covers. The form has no approval: only
 * the risk owner approves, with the approval of its own.
 */
export const createRiskFormSchema = (
  t: (key: string) => string,
  internalAuditorIds: ReadonlySet<string> = new Set()
) =>
  z
    .object({
      title: z
        .string()
        .trim()
        .min(1, t("risks.errors.titleRequired"))
        .max(RISK_TITLE_MAX_LENGTH, t("risks.errors.tooLong")),
      category: z.string().trim().max(RISK_CATEGORY_MAX_LENGTH, t("risks.errors.tooLong")),
      description: z.string().trim().max(RISK_TEXT_MAX_LENGTH, t("risks.errors.tooLong")),
      ownerId: z.string().min(1, t("risks.errors.ownerRequired")),
      likelihood: ratingField(t("risks.errors.ratingRange")),
      impact: ratingField(t("risks.errors.ratingRange")),
      treatment: RiskTreatmentSchema,
      treatmentPlan: z.string().trim().max(RISK_TEXT_MAX_LENGTH, t("risks.errors.tooLong")),
      residualLevel: RiskLevelSchema.nullable(),
      status: RiskStatusSchema,
      acceptanceJustification: z
        .string()
        .trim()
        .max(RISK_JUSTIFICATION_MAX_LENGTH, t("risks.errors.tooLong")),
      assetIds: z
        .array(z.string())
        .min(1, t("risks.errors.assetRequired"))
        .max(RISK_LINKS_MAX, t("risks.errors.tooManyLinks")),
      controlIds: z.array(z.string()).max(RISK_LINKS_MAX, t("risks.errors.tooManyLinks")),
      vulnerabilityIds: z.array(z.string()).max(RISK_LINKS_MAX, t("risks.errors.tooManyLinks")),
    })
    .superRefine((values, ctx) => {
      if (
        values.treatment === RiskTreatment.ACCEPTANCE &&
        values.acceptanceJustification.length === 0
      ) {
        ctx.addIssue({
          code: "custom",
          path: ["acceptanceJustification"],
          message: t("risks.errors.justificationRequired"),
        });
      }
      if (internalAuditorIds.has(values.ownerId)) {
        ctx.addIssue({
          code: "custom",
          path: ["ownerId"],
          message: t("risks.errors.ownerInternalAuditor"),
        });
      }
    });

/**
 * The review form with translated messages; `t` is the `compliance`
 * translator. It mirrors the server: the review day is not after the
 * viewer's today, a quick check the server repeats on its own calendar; the
 * next review lies after it and at most two years later; the note is
 * required; the outcome is a reassessment, never an approval. The outcome
 * select starts empty, so the outcome is always a choice.
 */
export const createRiskReviewFormSchema = (
  t: (key: string) => string,
  today: string = todayDateOnly()
) =>
  z
    .object({
      reviewedOn: z.string().trim(),
      outcome: z
        .string()
        .min(1, t("risks.review.errors.outcomeRequired"))
        .pipe(RiskRecordableReviewOutcomeSchema),
      note: z
        .string()
        .trim()
        .min(1, t("risks.review.errors.noteRequired"))
        .max(RISK_REVIEW_NOTE_MAX_LENGTH, t("risks.errors.tooLong")),
      reviewerIds: z
        .array(z.string())
        .max(RISK_REVIEW_REVIEWERS_MAX, t("risks.review.errors.tooManyReviewers")),
      nextReviewOn: z.string().trim(),
    })
    .superRefine((values, ctx) => {
      const reviewedOnValid = dateOnlySchema.safeParse(values.reviewedOn).success;
      if (!reviewedOnValid) {
        ctx.addIssue({
          code: "custom",
          path: ["reviewedOn"],
          message: t("risks.review.errors.reviewedOnRequired"),
        });
      } else if (values.reviewedOn > today) {
        ctx.addIssue({
          code: "custom",
          path: ["reviewedOn"],
          message: t("risks.review.errors.reviewedOnFuture"),
        });
      }
      if (!dateOnlySchema.safeParse(values.nextReviewOn).success) {
        ctx.addIssue({
          code: "custom",
          path: ["nextReviewOn"],
          message: t("risks.review.errors.nextReviewRequired"),
        });
        return;
      }
      if (!reviewedOnValid) return;
      if (values.nextReviewOn <= values.reviewedOn) {
        ctx.addIssue({
          code: "custom",
          path: ["nextReviewOn"],
          message: t("risks.review.errors.nextReviewNotAfter"),
        });
      } else if (
        values.nextReviewOn >
        addMonthsToDateOnly(values.reviewedOn, RISK_REVIEW_INTERVAL_MAX_MONTHS)
      ) {
        ctx.addIssue({
          code: "custom",
          path: ["nextReviewOn"],
          message: t("risks.review.errors.nextReviewTooLate"),
        });
      }
    });

/**
 * The owner's approval form with translated messages; `t` is the
 * `compliance` translator. The approval is dated today on the server, so the
 * next review lies after the viewer's today and at most two years later, a
 * quick check the server repeats on its own calendar. The note is optional.
 */
export const createRiskApprovalFormSchema = (
  t: (key: string) => string,
  today: string = todayDateOnly()
) =>
  z
    .object({
      nextReviewOn: z.string().trim(),
      note: z.string().trim().max(RISK_APPROVAL_NOTE_MAX_LENGTH, t("risks.errors.tooLong")),
    })
    .superRefine((values, ctx) => {
      if (!dateOnlySchema.safeParse(values.nextReviewOn).success) {
        ctx.addIssue({
          code: "custom",
          path: ["nextReviewOn"],
          message: t("risks.review.errors.nextReviewRequired"),
        });
      } else if (values.nextReviewOn <= today) {
        ctx.addIssue({
          code: "custom",
          path: ["nextReviewOn"],
          message: t("risks.approve.errors.nextReviewNotAfterToday"),
        });
      } else if (
        values.nextReviewOn > addMonthsToDateOnly(today, RISK_REVIEW_INTERVAL_MAX_MONTHS)
      ) {
        ctx.addIssue({
          code: "custom",
          path: ["nextReviewOn"],
          message: t("risks.review.errors.nextReviewTooLate"),
        });
      }
    });

// ── Response Schemas ────────────────────────────────────────────────

export const riskAssetSchema = z.object({
  id: z.string(),
  key: z.string(),
  name: z.string(),
  /** Null while a level is unset, as on a discovered asset not yet reviewed. */
  criticality: CiaLevelSchema.nullable(),
});

/** The member who answers for a risk. */
export const riskOwnerSchema = z.object({
  id: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
});

/**
 * The member who approved a risk, its owner at that moment. The names are
 * null once the member is gone; the id stays.
 */
export const riskApproverSchema = z.object({
  id: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
});

export const riskRequirementSchema = z.object({
  id: z.string(),
  key: z.string(),
  code: z.string(),
  title: z.string(),
});

/** A control of the organization chosen to treat the risk. */
export const riskControlSchema = linkedControlSchema;

export const riskVulnerabilitySchema = z.object({
  id: z.string(),
  key: z.string(),
  title: z.string(),
  severity: z.custom<VulnerabilitySeverity>((value) => typeof value === "string"),
  status: z.custom<VulnerabilityStatus>((value) => typeof value === "string"),
});

/**
 * A risk row as the server returns it. `score` (likelihood × impact) and
 * `level` are derived. `controls` are the controls chosen to treat the risk,
 * by control number; `requirements` are the distinct requirements those
 * controls meet, derived and read-only. A row has no version and no link
 * ids: an edit first reads the risk's detail.
 */
export const riskListResponseSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number().int(),
  title: z.string(),
  category: z.string().nullable(),
  description: z.string().nullable(),
  owner: riskOwnerSchema,
  /** The owner's positions in the organization, such as CISO, in enum order; empty while unset. */
  ownerPositions: z.array(MemberPositionSchema),
  likelihood: z.number().int(),
  impact: z.number().int(),
  score: z.number().int(),
  level: RiskLevelSchema,
  treatment: RiskTreatmentSchema,
  treatmentPlan: z.string().nullable(),
  residualLevel: RiskLevelSchema.nullable(),
  status: RiskStatusSchema,
  approval: RiskApprovalSchema,
  /** The day of the owner's last approval, kept while the risk is back in review. */
  approvedOn: dateOnlySchema.nullable(),
  /** Null for a risk never approved, and for an approval typed before owners approved. */
  approvedBy: riskApproverSchema.nullable(),
  acceptanceJustification: z.string().nullable(),
  assets: z.array(riskAssetSchema),
  requirements: z.array(riskRequirementSchema),
  controls: z.array(riskControlSchema),
  vulnerabilities: z.array(riskVulnerabilitySchema),
  /** The day of the latest review; null until the first. */
  lastReviewedOn: dateOnlySchema.nullable(),
  /** The day the next review is due; null until the first review sets it. */
  nextReviewOn: dateOnlySchema.nullable(),
  /**
   * True when the next review day has passed or was never set. The server
   * decides it on the business calendar, the same rule as its overdue filter.
   */
  reviewOverdue: z.boolean(),
  ...registerAuditFields,
});

/** A member who took part in a review. */
export const riskReviewerSchema = z.object({
  id: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
});

/** One recorded review. Reviews are never changed; a correction is a new review. */
export const riskReviewSchema = z.object({
  id: z.string(),
  reviewedOn: dateOnlySchema,
  outcome: RiskReviewOutcomeSchema,
  note: z.string(),
  nextReviewOn: dateOnlySchema,
  reviewers: z.array(riskReviewerSchema),
  createdById: z.string(),
  createdAt: instantSchema,
});

/**
 * One risk as read by id, created or saved: the row plus its stored link sets
 * (each sorted, empty rather than null), which an update sends back unchanged
 * when it does not edit them, and the version the update is based on.
 */
export const riskDetailResponseSchema = riskListResponseSchema.extend({
  assetIds: z.array(z.string()),
  controlIds: z.array(z.string()),
  vulnerabilityIds: z.array(z.string()),
  /** The review history, newest review day first, then the newest recorded. */
  reviews: z.array(riskReviewSchema),
  /** The version to send with the next write of the risk. */
  version: z.number().int(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type RiskListParams = z.infer<typeof riskListParamsSchema>;
export type RiskCreateRequest = z.infer<typeof riskCreateRequestSchema>;
export type RiskUpdateRequest = z.infer<typeof riskUpdateRequestSchema>;
export type RiskFormInput = z.input<ReturnType<typeof createRiskFormSchema>>;
export type RiskFormValues = z.output<ReturnType<typeof createRiskFormSchema>>;
export type RiskAsset = z.infer<typeof riskAssetSchema>;
export type RiskRequirement = z.infer<typeof riskRequirementSchema>;
export type RiskControl = z.infer<typeof riskControlSchema>;
export type RiskVulnerability = z.infer<typeof riskVulnerabilitySchema>;
export type RiskListResponse = z.infer<typeof riskListResponseSchema>;
export type RiskDetailResponse = z.infer<typeof riskDetailResponseSchema>;
export type RiskReviewCreateRequest = z.infer<typeof riskReviewCreateRequestSchema>;
export type RiskReviewFormInput = z.input<ReturnType<typeof createRiskReviewFormSchema>>;
export type RiskReviewFormValues = z.output<ReturnType<typeof createRiskReviewFormSchema>>;
export type RiskApprovalCreateRequest = z.infer<typeof riskApprovalCreateRequestSchema>;
export type RiskApprovalFormInput = z.input<ReturnType<typeof createRiskApprovalFormSchema>>;
export type RiskApprovalFormValues = z.output<ReturnType<typeof createRiskApprovalFormSchema>>;
export type RiskApprover = z.infer<typeof riskApproverSchema>;
export type RiskReviewer = z.infer<typeof riskReviewerSchema>;
export type RiskOwner = z.infer<typeof riskOwnerSchema>;
export type RiskReview = z.infer<typeof riskReviewSchema>;

// ══ Policies ═══════════════════════════════════════════════════════

// ── Limits (mirror the policy request on the server) ─────────────────

export const POLICY_TITLE_MAX_LENGTH = 255;
export const POLICY_BODY_MAX_LENGTH = 100000;
export const POLICY_CONTROLS_MAX = 200;

// ── Enum Schemas ────────────────────────────────────────────────────

/** Server sort keys of the policy list; `key` sorts by the number behind it. */
export const PolicySortBySchema = z.enum(["key", "title", "updatedAt"]);
export type PolicySortBy = z.infer<typeof PolicySortBySchema>;
export const PolicySortBy = PolicySortBySchema.enum;
export const POLICY_SORT_BY: readonly PolicySortBy[] = PolicySortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** Query of the policy list, which is not paged. `key` and `ownerId` are exact matches. */
export const policyListParamsSchema = z.object({
  search: z.string().max(REGISTER_SEARCH_MAX_LENGTH).optional(),
  key: z.string().max(REGISTER_KEY_MAX_LENGTH).optional(),
  ownerId: z.string().optional(),
  controlId: z.string().optional(),
  sortBy: PolicySortBySchema,
  sortDirection: SortDirectionSchema,
});

/** Body of create. The server sets the key. `controlIds` may be empty. */
export const policyCreateRequestSchema = z.object({
  title: z.string().min(1).max(POLICY_TITLE_MAX_LENGTH),
  /** A person who is an active member of the organization, who answers for the policy. */
  ownerId: z.guid(),
  body: z.string().min(1).max(POLICY_BODY_MAX_LENGTH),
  controlIds: z.array(z.string()).max(POLICY_CONTROLS_MAX),
});

/**
 * Body of the full edit, based on the version of the policy copy it was
 * filled from. `controlIds` is the full new set, not a delta.
 */
export const policyUpdateRequestSchema = policyCreateRequestSchema.extend({
  version: registerVersionSchema,
});

// ── Form Schema ─────────────────────────────────────────────────────

/** The policy form with translated messages; `t` is the `compliance` translator. */
export const createPolicyFormSchema = (t: (key: string) => string) =>
  z.object({
    title: z
      .string()
      .trim()
      .min(1, t("policies.errors.titleRequired"))
      .max(POLICY_TITLE_MAX_LENGTH, t("policies.errors.tooLong")),
    ownerId: z.string().min(1, t("policies.errors.ownerRequired")),
    body: z
      .string()
      .refine((value) => value.trim().length > 0, t("policies.errors.bodyRequired"))
      .refine((value) => value.length <= POLICY_BODY_MAX_LENGTH, t("policies.errors.tooLong")),
    controlIds: z.array(z.string()).max(POLICY_CONTROLS_MAX, t("policies.errors.tooManyControls")),
  });

// ── Response Schemas ────────────────────────────────────────────────

/** A control the policy covers, with its outcome. */
export const policyControlSchema = linkedControlSchema;

/**
 * The member who answers for a policy. The names are null once the member is
 * gone; the id stays.
 */
export const policyOwnerSchema = z.object({
  id: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
});

/**
 * A policy row as the server returns it: no text, no controls and no
 * version, so the panel and an edit first read the policy's detail. A policy
 * has no status: one that exists is in force.
 */
export const policyListResponseSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number().int(),
  title: z.string(),
  owner: policyOwnerSchema,
  /** The owner's positions in the organization, such as CISO, in enum order; empty when none. */
  ownerPositions: z.array(MemberPositionSchema),
  ...registerAuditFields,
});

/**
 * One policy as read by id, created or saved: the row plus its
 * Markdown text, its controls (by control number), the stored control ids an
 * edit sends back, its creator and the version the next write is based on.
 */
export const policyDetailResponseSchema = policyListResponseSchema.extend({
  body: z.string(),
  controls: z.array(policyControlSchema),
  controlIds: z.array(z.string()),
  createdById: z.string().nullable(),
  createdByFirstName: z.string().nullable(),
  createdByLastName: z.string().nullable(),
  /** The version to send with the next write of the policy. */
  version: z.number().int(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type PolicyListParams = z.infer<typeof policyListParamsSchema>;
export type PolicyCreateRequest = z.infer<typeof policyCreateRequestSchema>;
export type PolicyUpdateRequest = z.infer<typeof policyUpdateRequestSchema>;
export type PolicyFormInput = z.input<ReturnType<typeof createPolicyFormSchema>>;
export type PolicyFormValues = z.output<ReturnType<typeof createPolicyFormSchema>>;
export type PolicyControl = z.infer<typeof policyControlSchema>;
export type PolicyOwner = z.infer<typeof policyOwnerSchema>;
export type PolicyListResponse = z.infer<typeof policyListResponseSchema>;
export type PolicyDetailResponse = z.infer<typeof policyDetailResponseSchema>;

// ══ Evidence ═══════════════════════════════════════════════════════

// ── Limits (mirror the evidence request on the server) ───────────────

export const EVIDENCE_TITLE_MAX_LENGTH = 255;
export const EVIDENCE_DESCRIPTION_MAX_LENGTH = 20000;
export const EVIDENCE_CONTROLS_MAX = 200;

// ── Enum Schemas ────────────────────────────────────────────────────

/**
 * Where the proof comes from. Exactly one source matches the type: a Kazan
 * pull request, a ticket, a drill ticket, a backup run, one or more
 * attached files, or a device check. TICKET and DRILL both cite a ticket
 * through `ticketId`; DRILL only accepts a ticket of type DRILL. Declaration
 * order is display order, as on the server.
 */
export const EvidenceTypeSchema = z.enum([
  "PULL_REQUEST",
  "TICKET",
  "DRILL",
  "BACKUP_RUN",
  "FILE",
  "DEVICE_POSTURE",
]);
export type EvidenceType = z.infer<typeof EvidenceTypeSchema>;
export const EvidenceType = EvidenceTypeSchema.enum;
export const EVIDENCE_TYPES: readonly EvidenceType[] = EvidenceTypeSchema.options;

/**
 * Types only Kazan records. A device check stays what the Mac reported, so
 * the server refuses to create or edit such evidence; it may be deleted.
 */
const SYSTEM_EVIDENCE_TYPES: readonly EvidenceType[] = [EvidenceType.DEVICE_POSTURE];

/** Types a person may choose when adding evidence. */
export const CREATABLE_EVIDENCE_TYPES: readonly EvidenceType[] = EVIDENCE_TYPES.filter(
  (type) => !SYSTEM_EVIDENCE_TYPES.includes(type)
);

/** Whether a person may edit evidence of this type. */
export function isEvidenceEditable(type: EvidenceType): boolean {
  return !SYSTEM_EVIDENCE_TYPES.includes(type);
}

/** Server sort keys of the evidence list; `key` sorts by the number behind it. */
export const EvidenceSortBySchema = z.enum([
  "key",
  "title",
  "type",
  "collectedAt",
  "validUntil",
  "updatedAt",
]);
export type EvidenceSortBy = z.infer<typeof EvidenceSortBySchema>;
export const EvidenceSortBy = EvidenceSortBySchema.enum;
export const EVIDENCE_SORT_BY: readonly EvidenceSortBy[] = EvidenceSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** Query of the evidence list, which is not paged. `key` is an exact match. */
export const evidenceListParamsSchema = z.object({
  search: z.string().max(REGISTER_SEARCH_MAX_LENGTH).optional(),
  key: z.string().max(REGISTER_KEY_MAX_LENGTH).optional(),
  type: EvidenceTypeSchema.optional(),
  controlId: z.string().optional(),
  sortBy: EvidenceSortBySchema,
  sortDirection: SortDirectionSchema,
});

/**
 * Body of create. Only the source column of the type is set; the others are
 * null. The controls are set by the update.
 */
export const evidenceCreateRequestSchema = z.object({
  title: z.string().min(1).max(EVIDENCE_TITLE_MAX_LENGTH),
  description: z.string().max(EVIDENCE_DESCRIPTION_MAX_LENGTH).nullable(),
  type: EvidenceTypeSchema,
  pullRequestId: z.string().nullable(),
  ticketId: z.string().nullable(),
  backupRunId: z.string().nullable(),
  collectedAt: dateOnlySchema,
  validUntil: dateOnlySchema.nullable(),
});

/**
 * Body of the full edit, based on the version of the evidence copy it was
 * filled from. `controlIds` is the full new set of controls the item proves,
 * not a delta; it may be empty.
 */
export const evidenceUpdateRequestSchema = evidenceCreateRequestSchema.extend({
  controlIds: z.array(z.string()).max(EVIDENCE_CONTROLS_MAX),
  version: registerVersionSchema,
});

// ── Form Schema ─────────────────────────────────────────────────────

interface EvidenceFormOptions {
  /**
   * True when files are staged before the evidence exists (create): a file
   * evidence then needs at least one. On edit the files are uploaded at once.
   */
  requireStagedFiles: boolean;
}

/**
 * The evidence form with translated messages; `t` is the `compliance`
 * translator. The source field of the chosen type is required; valid until,
 * when set, may not lie before the collection date.
 */
export const createEvidenceFormSchema = (
  t: (key: string) => string,
  { requireStagedFiles }: EvidenceFormOptions
) =>
  z
    .object({
      title: z
        .string()
        .trim()
        .min(1, t("evidence.errors.titleRequired"))
        .max(EVIDENCE_TITLE_MAX_LENGTH, t("evidence.errors.tooLong")),
      description: z
        .string()
        .trim()
        .max(EVIDENCE_DESCRIPTION_MAX_LENGTH, t("evidence.errors.tooLong")),
      type: EvidenceTypeSchema,
      pullRequest: z.string().trim(),
      ticketId: z.string(),
      backupRunId: z.string(),
      stagedFileCount: z.number().int().min(0),
      collectedAt: dateOnlySchema.or(z.literal("")),
      validUntil: dateOnlySchema.or(z.literal("")),
      controlIds: z
        .array(z.string())
        .max(EVIDENCE_CONTROLS_MAX, t("evidence.errors.tooManyControls")),
    })
    .superRefine((values, ctx) => {
      if (values.collectedAt === "") {
        ctx.addIssue({
          code: "custom",
          path: ["collectedAt"],
          message: t("evidence.errors.collectedAtRequired"),
        });
      }
      if (values.validUntil !== "" && values.collectedAt !== "") {
        if (values.validUntil < values.collectedAt) {
          ctx.addIssue({
            code: "custom",
            path: ["validUntil"],
            message: t("evidence.errors.validUntilBeforeCollected"),
          });
        }
      }
      switch (values.type) {
        case EvidenceType.PULL_REQUEST:
          if (!pullRequestIdFromInput(values.pullRequest)) {
            ctx.addIssue({
              code: "custom",
              path: ["pullRequest"],
              message: t("evidence.errors.pullRequestRequired"),
            });
          }
          break;
        case EvidenceType.TICKET:
          if (values.ticketId === "") {
            ctx.addIssue({
              code: "custom",
              path: ["ticketId"],
              message: t("evidence.errors.ticketRequired"),
            });
          }
          break;
        case EvidenceType.DRILL:
          if (values.ticketId === "") {
            ctx.addIssue({
              code: "custom",
              path: ["ticketId"],
              message: t("evidence.errors.drillTicketRequired"),
            });
          }
          break;
        case EvidenceType.BACKUP_RUN:
          if (values.backupRunId === "") {
            ctx.addIssue({
              code: "custom",
              path: ["backupRunId"],
              message: t("evidence.errors.backupRunRequired"),
            });
          }
          break;
        case EvidenceType.FILE:
          if (requireStagedFiles && values.stagedFileCount === 0) {
            ctx.addIssue({
              code: "custom",
              path: ["stagedFileCount"],
              message: t("evidence.errors.fileRequired"),
            });
          }
          break;
        case EvidenceType.DEVICE_POSTURE:
          ctx.addIssue({
            code: "custom",
            path: ["type"],
            message: t("evidence.errors.systemType"),
          });
          break;
      }
    });

// ── Response Schemas ────────────────────────────────────────────────

/** A control the evidence proves, with its outcome. */
export const evidenceControlSchema = linkedControlSchema;

/**
 * An evidence row as the server returns it. Only the source of its type is
 * set: a Kazan pull request share, a ticket (TICKET and DRILL) or a backup
 * run, each with its id and the display fields of that source. Every display field may be
 * null, for instance once the source is deleted; the ticket's key and title
 * are also null for a reader who is not on the ticket's board. A row has no
 * version and no control ids: an edit first reads the item's detail.
 */
export const evidenceListResponseSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number().int(),
  title: z.string(),
  description: z.string().nullable(),
  type: EvidenceTypeSchema,
  pullRequestId: z.string().nullable(),
  pullRequestTitle: z.string().nullable(),
  pullRequestNumber: z.number().int().nullable(),
  /** The GitHub repository as `owner/name`. */
  pullRequestRepository: z.string().nullable(),
  ticketId: z.string().nullable(),
  ticketKey: z.string().nullable(),
  ticketTitle: z.string().nullable(),
  backupRunId: z.string().nullable(),
  /** The run's name at its backup provider. */
  backupRunName: z.string().nullable(),
  backupRunCompletedAt: instantSchema.nullable(),
  collectedAt: dateOnlySchema,
  collectedById: z.string().nullable(),
  collectedByFirstName: z.string().nullable(),
  collectedByLastName: z.string().nullable(),
  validUntil: dateOnlySchema.nullable(),
  controls: z.array(evidenceControlSchema),
  ...registerAuditFields,
});

/**
 * One evidence item as read by id, created or saved: the row plus its stored
 * control set (sorted, empty rather than null) and the version an update is
 * based on.
 */
export const evidenceDetailResponseSchema = evidenceListResponseSchema.extend({
  controlIds: z.array(z.string()),
  /** The version to send with the next write of the evidence. */
  version: z.number().int(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type EvidenceListParams = z.infer<typeof evidenceListParamsSchema>;
export type EvidenceCreateRequest = z.infer<typeof evidenceCreateRequestSchema>;
export type EvidenceUpdateRequest = z.infer<typeof evidenceUpdateRequestSchema>;
export type EvidenceFormInput = z.input<ReturnType<typeof createEvidenceFormSchema>>;
export type EvidenceFormValues = z.output<ReturnType<typeof createEvidenceFormSchema>>;
export type EvidenceControl = z.infer<typeof evidenceControlSchema>;
export type EvidenceListResponse = z.infer<typeof evidenceListResponseSchema>;
export type EvidenceDetailResponse = z.infer<typeof evidenceDetailResponseSchema>;
