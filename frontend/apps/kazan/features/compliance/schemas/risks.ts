import { z } from "zod";
import { dateOnlySchema, instantSchema } from "@oba/shared/lib/date-schemas";
import { CiaLevelSchema } from "./assets";

// ── Limits (mirror the risk request on the server) ───────────────────

export const RISK_TITLE_MAX_LENGTH = 255;
export const RISK_CATEGORY_MAX_LENGTH = 100;
export const RISK_OWNER_ROLE_MAX_LENGTH = 100;
export const RISK_TEXT_MAX_LENGTH = 20000;
export const RISK_APPROVED_BY_MAX_LENGTH = 255;
export const RISK_JUSTIFICATION_MAX_LENGTH = 2000;
export const RISK_ASSETS_MAX = 50;
export const RISK_LINKS_MAX = 100;

/** Likelihood and impact are each rated 1 to 5; their product is the score. */
export const RISK_RATING_MIN = 1;
export const RISK_RATING_MAX = 5;
export const RISK_RATINGS: readonly number[] = [1, 2, 3, 4, 5];

// ── Enum Schemas ────────────────────────────────────────────────────

/** Level of a score, lowest first: 1–5 low, 6–10 medium, 11–15 high, 16–25 critical. */
export const RiskLevelSchema = z.enum(["LOW", "MEDIUM", "HIGH", "CRITICAL"]);
export type RiskLevel = z.infer<typeof RiskLevelSchema>;
export const RiskLevel = RiskLevelSchema.enum;
export const RISK_LEVELS: readonly RiskLevel[] = RiskLevelSchema.options;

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
  "ownerRole",
  "updatedAt",
]);
export type RiskSortBy = z.infer<typeof RiskSortBySchema>;
export const RISK_SORT_BY: readonly RiskSortBy[] = RiskSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** Query of the risk list, which is not paged. `key` and `ownerRole` are exact matches. */
export const riskListParamsSchema = z.object({
  search: z.string().optional(),
  key: z.string().optional(),
  status: RiskStatusSchema.optional(),
  treatment: RiskTreatmentSchema.optional(),
  approval: RiskApprovalSchema.optional(),
  ownerRole: z.string().optional(),
  assetId: z.string().optional(),
  requirementId: z.string().optional(),
  vulnerabilityId: z.string().optional(),
  sortBy: RiskSortBySchema,
  sortDirection: z.enum(["asc", "desc"]),
});

/**
 * Body of create and of the full edit, with the asset and vulnerability
 * links. A risk is a scenario on at least one asset. The request has no key,
 * number or score.
 */
export const riskRequestSchema = z.object({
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
  assetIds: z.array(z.string()).min(1).max(RISK_ASSETS_MAX),
  vulnerabilityIds: z.array(z.string()).max(RISK_LINKS_MAX),
});

/** Replaces the risk's requirement links within one framework; may be empty. */
export const riskRequirementsRequestSchema = z.object({
  frameworkKey: z.string().min(1),
  requirementIds: z.array(z.string()).max(RISK_LINKS_MAX),
});

// ── Form Schema ─────────────────────────────────────────────────────

/** Today as `YYYY-MM-DD` in the reader's time zone, the latest approval date allowed. */
export function todayDateOnly(now: Date = new Date()): string {
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");
  return `${now.getFullYear()}-${month}-${day}`;
}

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
        .max(RISK_ASSETS_MAX, t("risks.errors.tooManyLinks")),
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
  criticality: CiaLevelSchema,
});

export const riskRequirementSchema = z.object({
  id: z.string(),
  key: z.string(),
  code: z.string(),
  title: z.string(),
});

/** A Kazan control derived through the risk's requirements; read-only here. */
export const riskControlSchema = z.object({
  id: z.string(),
  key: z.string(),
  name: z.string(),
  outcome: z.string(),
});

export const riskVulnerabilitySchema = z.object({
  id: z.string(),
  key: z.string(),
  title: z.string(),
  severity: z.string(),
  status: z.string(),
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
  createdAt: instantSchema,
  updatedAt: instantSchema,
});

// ── Inferred Types ──────────────────────────────────────────────────

export type RiskListParams = z.infer<typeof riskListParamsSchema>;
export type RiskRequest = z.infer<typeof riskRequestSchema>;
export type RiskRequirementsRequest = z.infer<typeof riskRequirementsRequestSchema>;
export type RiskFormInput = z.input<ReturnType<typeof createRiskFormSchema>>;
export type RiskFormValues = z.output<ReturnType<typeof createRiskFormSchema>>;
export type RiskAsset = z.infer<typeof riskAssetSchema>;
export type RiskRequirement = z.infer<typeof riskRequirementSchema>;
export type RiskControl = z.infer<typeof riskControlSchema>;
export type RiskVulnerability = z.infer<typeof riskVulnerabilitySchema>;
export type Risk = z.infer<typeof riskSchema>;
