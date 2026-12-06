import { z } from "zod";
import { dateOnlySchema, instantSchema } from "@oba/shared/lib/date-schemas";
import { todayDateOnly } from "@oba/shared/lib/date-only";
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
  /** The member is not an organization admin (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
} as const;

/** Refusals of a risk write that the client names in its own words. */
export const RISK_ERROR_CODES = {
  /** The risk is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_026",
  /** Approval date and approvers do not match the approval (422). */
  approvalInconsistent: "KAZ_VAL_069",
  /** Acceptance without a justification (422). */
  justificationRequired: "KAZ_VAL_070",
  /** A linked vulnerability is not a live vulnerability of the organization (422). */
  vulnerabilityNotFound: "KAZ_VAL_071",
  /** A linked asset is not an asset of the organization (422). */
  assetNotFound: "KAZ_VAL_072",
  /** The framework of the requirement links is unknown (404). */
  frameworkNotFound: "KAZ_NOT_025",
  /** A linked requirement is not of the framework named in the request (422). */
  requirementNotInFramework: "KAZ_VAL_068",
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
 * Body of create and of the full edit. On create a missing outcome is `TODO`;
 * on edit a missing outcome keeps the stored one. A missing status is derived
 * from the outcome, or kept on an edit that does not change the outcome.
 */
export const controlRequestSchema = z.object({
  name: z.string().min(1).max(CONTROL_NAME_MAX_LENGTH),
  description: z.string().max(CONTROL_TEXT_MAX_LENGTH).nullable().optional(),
  expected: z.string().min(1).max(CONTROL_TEXT_MAX_LENGTH),
  weight: z.number().int().min(CONTROL_WEIGHT_MIN).max(CONTROL_WEIGHT_MAX),
  category: ControlCategorySchema.nullable().optional(),
  outcome: ControlOutcomeSchema.nullable().optional(),
  status: ControlStatusSchema.nullable().optional(),
});

export const controlOutcomeRequestSchema = z.object({
  outcome: ControlOutcomeSchema,
});

export const controlStatusRequestSchema = z.object({
  status: ControlStatusSchema,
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
 * Query of the requirement list, which is not paged. `search` matches code or
 * title in part; `applicable` keeps only the applicable or the excluded rows.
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
export const applicabilityRequestSchema = z.object({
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
 * A control as the server returns it. `key` (such as `KCTL-23`) and `number`
 * are handed out by the server on create and never change; no request carries
 * them.
 */
export const controlSchema = z.object({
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
 * The organization's current score. Before the first scoring change it is
 * `0`, `UNKNOWN`, an empty breakdown, no scorable control and a null
 * `lastCalculatedAt`. The breakdown is keyed by category name and holds only
 * categories with at least one scorable control.
 */
export const complianceScoreSchema = z.object({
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
export const complianceScoreTrendPointSchema = z.object({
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
export const complianceReadinessSchema = z.object({
  requirementCount: z.number().int(),
  applicableCount: z.number().int(),
  notApplicableCount: z.number().int(),
  implementedCount: z.number().int(),
  partiallyImplementedCount: z.number().int(),
  notImplementedCount: z.number().int(),
  readinessPercentage: z.number().int(),
});

export const complianceFrameworkSchema = z.object({
  id: z.string(),
  key: z.string(),
  name: z.string(),
  version: z.string(),
  publisher: z.string(),
  description: z.string().nullable(),
  readiness: complianceReadinessSchema,
});

/** A control linked to a requirement, as the requirement row shows it. */
export const requirementControlSchema = z.object({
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
export const complianceRequirementSchema = z.object({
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
  controls: z.array(requirementControlSchema),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type ControlRequest = z.infer<typeof controlRequestSchema>;
export type ControlOutcomeRequest = z.infer<typeof controlOutcomeRequestSchema>;
export type ControlStatusRequest = z.infer<typeof controlStatusRequestSchema>;
export type ControlListParams = z.infer<typeof controlListParamsSchema>;
/** What the form fields hold: number inputs may still be strings. */
export type ControlFormInput = z.input<ReturnType<typeof createControlFormSchema>>;
/** What the form submits after validation. */
export type ControlFormValues = z.output<ReturnType<typeof createControlFormSchema>>;
export type Control = z.infer<typeof controlSchema>;
export type ComplianceScore = z.infer<typeof complianceScoreSchema>;
export type ComplianceScoreTrendPoint = z.infer<typeof complianceScoreTrendPointSchema>;
export type ComplianceReadiness = z.infer<typeof complianceReadinessSchema>;
export type ComplianceFramework = z.infer<typeof complianceFrameworkSchema>;
export type ComplianceRequirement = z.infer<typeof complianceRequirementSchema>;
export type FrameworkListParams = z.infer<typeof frameworkListParamsSchema>;
export type RequirementListParams = z.infer<typeof requirementListParamsSchema>;
export type ApplicabilityRequest = z.infer<typeof applicabilityRequestSchema>;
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
export const ASSET_OWNER_ROLE_MAX_LENGTH = 100;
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

/** Server sort keys of the asset list; `key` sorts by the number behind it. */
export const AssetSortBySchema = z.enum(["key", "name", "category", "status", "updatedAt"]);
export type AssetSortBy = z.infer<typeof AssetSortBySchema>;
export const AssetSortBy = AssetSortBySchema.enum;
export const ASSET_SORT_BY: readonly AssetSortBy[] = AssetSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** Query of the asset list, which is not paged. `key` is an exact match. */
export const assetListParamsSchema = z.object({
  search: z.string().max(REGISTER_SEARCH_MAX_LENGTH).optional(),
  key: z.string().max(REGISTER_KEY_MAX_LENGTH).optional(),
  category: AssetCategorySchema.optional(),
  status: AssetStatusSchema.optional(),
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
  ownerRole: z.string().min(1).max(ASSET_OWNER_ROLE_MAX_LENGTH),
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
      ownerRole: z
        .string()
        .trim()
        .min(1, t("assets.errors.ownerRoleRequired"))
        .max(ASSET_OWNER_ROLE_MAX_LENGTH, t("assets.errors.tooLong")),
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

/**
 * An asset as the server returns it. `criticality` is derived on every read
 * as the median of confidentiality, integrity and availability.
 */
export const assetSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number().int(),
  name: z.string(),
  category: AssetCategorySchema,
  ownerRole: z.string(),
  location: z.string().nullable(),
  confidentiality: CiaLevelSchema,
  integrity: CiaLevelSchema,
  availability: CiaLevelSchema,
  /** Null while a level is unset, as on a discovered asset not yet reviewed. */
  criticality: CiaLevelSchema.nullish(),
  description: z.string().nullable(),
  status: AssetStatusSchema,
  retirementReason: z.string().nullable(),
  risks: z.array(assetRiskSchema),
  /** The controls that protect the asset, by control number. */
  controls: z.array(linkedControlSchema),
  /** The version to send with the next write of the asset. */
  version: z.number().int(),
  ...registerAuditFields,
});

// ── Inferred Types ──────────────────────────────────────────────────

export type AssetListParams = z.infer<typeof assetListParamsSchema>;
export type AssetCreateRequest = z.infer<typeof assetCreateRequestSchema>;
export type AssetUpdateRequest = z.infer<typeof assetUpdateRequestSchema>;
export type AssetFormInput = z.input<ReturnType<typeof createAssetFormSchema>>;
export type AssetFormValues = z.output<ReturnType<typeof createAssetFormSchema>>;
export type AssetRisk = z.infer<typeof assetRiskSchema>;
export type Asset = z.infer<typeof assetSchema>;

// ══ Risks ══════════════════════════════════════════════════════════

// ── Limits (mirror the risk request on the server) ───────────────────

export const RISK_TITLE_MAX_LENGTH = 255;
export const RISK_CATEGORY_MAX_LENGTH = 100;
export const RISK_OWNER_ROLE_MAX_LENGTH = 100;
export const RISK_TEXT_MAX_LENGTH = 20000;
export const RISK_APPROVED_BY_MAX_LENGTH = 255;
export const RISK_JUSTIFICATION_MAX_LENGTH = 2000;
export const RISK_FRAMEWORK_KEY_MAX_LENGTH = 32;
/** Most ids one link list of a risk may hold: assets, requirements or vulnerabilities. */
export const RISK_LINKS_MAX = 200;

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

export const RiskApprovalSchema = z.enum(["DRAFT", "APPROVED"]);
export type RiskApproval = z.infer<typeof RiskApprovalSchema>;
export const RiskApproval = RiskApprovalSchema.enum;
export const RISK_APPROVALS: readonly RiskApproval[] = RiskApprovalSchema.options;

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
]);
export type RiskSortBy = z.infer<typeof RiskSortBySchema>;
export const RiskSortBy = RiskSortBySchema.enum;
export const RISK_SORT_BY: readonly RiskSortBy[] = RiskSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** Query of the risk list, which is not paged. `key` and `ownerRole` are exact matches. */
export const riskListParamsSchema = z.object({
  search: z.string().max(REGISTER_SEARCH_MAX_LENGTH).optional(),
  key: z.string().max(REGISTER_KEY_MAX_LENGTH).optional(),
  status: RiskStatusSchema.optional(),
  treatment: RiskTreatmentSchema.optional(),
  approval: RiskApprovalSchema.optional(),
  ownerRole: z.string().optional(),
  assetId: z.string().optional(),
  requirementId: z.string().optional(),
  vulnerabilityId: z.string().optional(),
  sortBy: RiskSortBySchema,
  sortDirection: SortDirectionSchema,
});

/**
 * Body of create, with the asset links: a risk is a scenario on at least one
 * asset. The request has no key, number or score. Requirement and
 * vulnerability links have their own endpoints.
 */
export const riskCreateRequestSchema = z.object({
  title: z.string().min(1).max(RISK_TITLE_MAX_LENGTH),
  category: z.string().max(RISK_CATEGORY_MAX_LENGTH).nullable(),
  description: z.string().max(RISK_TEXT_MAX_LENGTH).nullable(),
  ownerRole: z.string().min(1).max(RISK_OWNER_ROLE_MAX_LENGTH),
  likelihood: z.number().int().min(RISK_RATING_MIN).max(RISK_RATING_MAX),
  impact: z.number().int().min(RISK_RATING_MIN).max(RISK_RATING_MAX),
  treatment: RiskTreatmentSchema,
  treatmentPlan: z.string().max(RISK_TEXT_MAX_LENGTH).nullable(),
  residualLevel: RiskLevelSchema.nullable(),
  status: RiskStatusSchema,
  approval: RiskApprovalSchema,
  approvedOn: dateOnlySchema.nullable(),
  approvedBy: z.string().max(RISK_APPROVED_BY_MAX_LENGTH).nullable(),
  acceptanceJustification: z.string().max(RISK_JUSTIFICATION_MAX_LENGTH).nullable(),
  assetIds: z.array(z.string()).min(1).max(RISK_LINKS_MAX),
});

/** Body of the full edit, based on the version of the risk copy it was filled from. */
export const riskUpdateRequestSchema = riskCreateRequestSchema.extend({
  version: registerVersionSchema,
});

/** Replaces the risk's requirement links within one framework; may be empty. */
export const riskRequirementsRequestSchema = z.object({
  frameworkKey: z.string().min(1).max(RISK_FRAMEWORK_KEY_MAX_LENGTH),
  requirementIds: z.array(z.string()).max(RISK_LINKS_MAX),
  version: registerVersionSchema,
});

/** Replaces the vulnerabilities that make the risk more likely; may be empty. */
export const riskVulnerabilitiesRequestSchema = z.object({
  vulnerabilityIds: z.array(z.string()).max(RISK_LINKS_MAX),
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
 * translator. At least one asset is required. Approval date and approvers are
 * required only when approved, and the date may not lie in the future; a
 * justification is required only for acceptance.
 */
export const createRiskFormSchema = (t: (key: string) => string, today: string = todayDateOnly()) =>
  z
    .object({
      title: z
        .string()
        .trim()
        .min(1, t("risks.errors.titleRequired"))
        .max(RISK_TITLE_MAX_LENGTH, t("risks.errors.tooLong")),
      category: z.string().trim().max(RISK_CATEGORY_MAX_LENGTH, t("risks.errors.tooLong")),
      description: z.string().trim().max(RISK_TEXT_MAX_LENGTH, t("risks.errors.tooLong")),
      ownerRole: z
        .string()
        .trim()
        .min(1, t("risks.errors.ownerRoleRequired"))
        .max(RISK_OWNER_ROLE_MAX_LENGTH, t("risks.errors.tooLong")),
      likelihood: ratingField(t("risks.errors.ratingRange")),
      impact: ratingField(t("risks.errors.ratingRange")),
      treatment: RiskTreatmentSchema,
      treatmentPlan: z.string().trim().max(RISK_TEXT_MAX_LENGTH, t("risks.errors.tooLong")),
      residualLevel: RiskLevelSchema.nullable(),
      status: RiskStatusSchema,
      approval: RiskApprovalSchema,
      approvedOn: z.string().trim(),
      approvedBy: z.string().trim().max(RISK_APPROVED_BY_MAX_LENGTH, t("risks.errors.tooLong")),
      acceptanceJustification: z
        .string()
        .trim()
        .max(RISK_JUSTIFICATION_MAX_LENGTH, t("risks.errors.tooLong")),
      assetIds: z
        .array(z.string())
        .min(1, t("risks.errors.assetRequired"))
        .max(RISK_LINKS_MAX, t("risks.errors.tooManyLinks")),
      requirementIds: z.array(z.string()).max(RISK_LINKS_MAX, t("risks.errors.tooManyLinks")),
      vulnerabilityIds: z.array(z.string()).max(RISK_LINKS_MAX, t("risks.errors.tooManyLinks")),
    })
    .superRefine((values, ctx) => {
      if (values.approval === RiskApproval.APPROVED) {
        if (!dateOnlySchema.safeParse(values.approvedOn).success) {
          ctx.addIssue({
            code: "custom",
            path: ["approvedOn"],
            message: t("risks.errors.approvedOnRequired"),
          });
        } else if (values.approvedOn > today) {
          ctx.addIssue({
            code: "custom",
            path: ["approvedOn"],
            message: t("risks.errors.approvedOnFuture"),
          });
        }
        if (values.approvedBy.length === 0) {
          ctx.addIssue({
            code: "custom",
            path: ["approvedBy"],
            message: t("risks.errors.approvedByRequired"),
          });
        }
      }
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
    });

// ── Response Schemas ────────────────────────────────────────────────

export const riskAssetSchema = z.object({
  id: z.string(),
  key: z.string(),
  name: z.string(),
  /** Null while a level is unset, as on a discovered asset not yet reviewed. */
  criticality: CiaLevelSchema.nullish(),
});

export const riskRequirementSchema = z.object({
  id: z.string(),
  key: z.string(),
  code: z.string(),
  title: z.string(),
});

/** A Kazan control derived through the risk's requirements; read-only here. */
export const riskControlSchema = linkedControlSchema;

export const riskVulnerabilitySchema = z.object({
  id: z.string(),
  key: z.string(),
  title: z.string(),
  severity: z.custom<VulnerabilitySeverity>((value) => typeof value === "string"),
  status: z.custom<VulnerabilityStatus>((value) => typeof value === "string"),
});

/**
 * A risk as the server returns it. `score` (likelihood × impact) and `level`
 * are derived; `controls` are the distinct controls linked to any of the
 * risk's requirements.
 */
export const riskSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number().int(),
  title: z.string(),
  category: z.string().nullable(),
  description: z.string().nullable(),
  ownerRole: z.string(),
  likelihood: z.number().int(),
  impact: z.number().int(),
  score: z.number().int(),
  level: RiskLevelSchema,
  treatment: RiskTreatmentSchema,
  treatmentPlan: z.string().nullable(),
  residualLevel: RiskLevelSchema.nullable(),
  status: RiskStatusSchema,
  approval: RiskApprovalSchema,
  approvedOn: dateOnlySchema.nullable(),
  approvedBy: z.string().nullable(),
  acceptanceJustification: z.string().nullable(),
  assets: z.array(riskAssetSchema),
  requirements: z.array(riskRequirementSchema),
  controls: z.array(riskControlSchema),
  vulnerabilities: z.array(riskVulnerabilitySchema),
  /** The version to send with the next write of the risk or its links. */
  version: z.number().int(),
  ...registerAuditFields,
});

// ── Inferred Types ──────────────────────────────────────────────────

export type RiskListParams = z.infer<typeof riskListParamsSchema>;
export type RiskCreateRequest = z.infer<typeof riskCreateRequestSchema>;
export type RiskUpdateRequest = z.infer<typeof riskUpdateRequestSchema>;
export type RiskRequirementsRequest = z.infer<typeof riskRequirementsRequestSchema>;
export type RiskVulnerabilitiesRequest = z.infer<typeof riskVulnerabilitiesRequestSchema>;
export type RiskFormInput = z.input<ReturnType<typeof createRiskFormSchema>>;
export type RiskFormValues = z.output<ReturnType<typeof createRiskFormSchema>>;
export type RiskAsset = z.infer<typeof riskAssetSchema>;
export type RiskRequirement = z.infer<typeof riskRequirementSchema>;
export type RiskControl = z.infer<typeof riskControlSchema>;
export type RiskVulnerability = z.infer<typeof riskVulnerabilitySchema>;
export type Risk = z.infer<typeof riskSchema>;

// ══ Evidence ═══════════════════════════════════════════════════════

// ── Limits (mirror the evidence request on the server) ───────────────

export const EVIDENCE_TITLE_MAX_LENGTH = 255;
export const EVIDENCE_DESCRIPTION_MAX_LENGTH = 20000;
export const EVIDENCE_CONTROLS_MAX = 200;

// ── Enum Schemas ────────────────────────────────────────────────────

/**
 * Where the proof comes from. Exactly one source matches the type: a Kazan
 * pull request, a ticket, a backup run, or one or more attached files.
 */
export const EvidenceTypeSchema = z.enum(["PULL_REQUEST", "TICKET", "BACKUP_RUN", "FILE"]);
export type EvidenceType = z.infer<typeof EvidenceTypeSchema>;
export const EvidenceType = EvidenceTypeSchema.enum;
export const EVIDENCE_TYPES: readonly EvidenceType[] = EvidenceTypeSchema.options;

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
 * null. The controls have their own endpoint.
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

/** Body of the full edit, based on the version of the evidence copy it was filled from. */
export const evidenceUpdateRequestSchema = evidenceCreateRequestSchema.extend({
  version: registerVersionSchema,
});

/** Replaces the controls the evidence proves; may be empty. */
export const evidenceControlsRequestSchema = z.object({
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
      }
    });

// ── Response Schemas ────────────────────────────────────────────────

/** A control the evidence proves, with its outcome. */
export const evidenceControlSchema = linkedControlSchema;

/**
 * An evidence item as the server returns it. Only the source of its type is
 * set: a Kazan pull request share, a ticket or a backup run, each with its
 * id and the display fields of that source. Every display field may be
 * null, for instance once the source is deleted.
 */
export const evidenceSchema = z.object({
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
  /** The version to send with the next write of the evidence or its controls. */
  version: z.number().int(),
  ...registerAuditFields,
});

// ── Inferred Types ──────────────────────────────────────────────────

export type EvidenceListParams = z.infer<typeof evidenceListParamsSchema>;
export type EvidenceCreateRequest = z.infer<typeof evidenceCreateRequestSchema>;
export type EvidenceUpdateRequest = z.infer<typeof evidenceUpdateRequestSchema>;
export type EvidenceControlsRequest = z.infer<typeof evidenceControlsRequestSchema>;
export type EvidenceFormInput = z.input<ReturnType<typeof createEvidenceFormSchema>>;
export type EvidenceFormValues = z.output<ReturnType<typeof createEvidenceFormSchema>>;
export type EvidenceControl = z.infer<typeof evidenceControlSchema>;
export type Evidence = z.infer<typeof evidenceSchema>;
