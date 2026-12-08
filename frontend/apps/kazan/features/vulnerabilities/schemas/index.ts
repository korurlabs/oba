import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";

// ── Limits (mirror the vulnerability request on the server) ─────────

export const VULNERABILITY_TITLE_MAX_LENGTH = 255;
export const VULNERABILITY_DESCRIPTION_MAX_LENGTH = 5000;
export const VULNERABILITY_SEARCH_MAX_LENGTH = 255;
/** The longest key filter the server takes. */
export const VULNERABILITY_KEY_MAX_LENGTH = 32;
export const IMPACT_SCORE_MIN = 0;
export const IMPACT_SCORE_MAX = 10;

/** Rows per page of the list; the server accepts 1 to 50. */
export const VULNERABILITY_PAGE_SIZE_OPTIONS = [10, 25, 50];

/**
 * An impact score as typed: up to two digits, then at most one decimal, with a
 * point or a comma. The range is checked after parsing.
 */
const IMPACT_SCORE_INPUT_PATTERN = /^\d{1,2}([.,]\d)?$/;

/**
 * True when a score has at most one decimal. Compared on the score times ten,
 * so 9.7, whose binary value is not exact, still counts as one decimal.
 */
export function hasOneDecimalAtMost(score: number): boolean {
  const scaled = score * 10;
  return Math.abs(scaled - Math.round(scaled)) < 1e-9;
}

// ── Error Codes ─────────────────────────────────────────────────────

/** Refusals of a vulnerability write that the client names in its own words. */
export const VULNERABILITY_ERROR_CODES = {
  /** The vulnerability is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_021",
  /** The member's role is too low: a guest for any call, a member for a delete (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch (422). */
  invalid: "GEN_VAL_001",
} as const;

// ── Enum Schemas ────────────────────────────────────────────────────

/** Workflow status, in the server's declaration order, which is also the display order. */
export const VulnerabilityStatusSchema = z.enum([
  "OPEN",
  "IN_PROGRESS",
  "IN_REVIEW",
  "RESOLVED",
  "RISK_ACCEPTED",
  "NOT_AFFECTED",
]);
export type VulnerabilityStatus = z.infer<typeof VulnerabilityStatusSchema>;
export const VulnerabilityStatus = VulnerabilityStatusSchema.enum;

export const VULNERABILITY_STATUSES: readonly VulnerabilityStatus[] =
  VulnerabilityStatusSchema.options;

/**
 * Severity band of an impact score on the CVSS scale, worst first. The server
 * derives it from the score on every read and sends it beside the score.
 */
export const VulnerabilitySeveritySchema = z.enum(["CRITICAL", "HIGH", "MEDIUM", "LOW", "NONE"]);
export type VulnerabilitySeverity = z.infer<typeof VulnerabilitySeveritySchema>;
export const VulnerabilitySeverity = VulnerabilitySeveritySchema.enum;

export const VULNERABILITY_SEVERITIES: readonly VulnerabilitySeverity[] =
  VulnerabilitySeveritySchema.options;

/** The `sortBy` values the server accepts; any other value sorts by impact score. */
export const VulnerabilitySortBySchema = z.enum([
  "key",
  "title",
  "impactScore",
  "status",
  "createdAt",
  "updatedAt",
]);
export type VulnerabilitySortBy = z.infer<typeof VulnerabilitySortBySchema>;

// ── Request Schemas ─────────────────────────────────────────────────

/**
 * Body of create and of the full edit. A missing status is `OPEN` on create
 * and keeps the stored one on an edit.
 */
export const vulnerabilityRequestSchema = z.object({
  title: z.string().trim().min(1).max(VULNERABILITY_TITLE_MAX_LENGTH),
  description: z.string().max(VULNERABILITY_DESCRIPTION_MAX_LENGTH).nullable().optional(),
  impactScore: z.number().min(IMPACT_SCORE_MIN).max(IMPACT_SCORE_MAX).refine(hasOneDecimalAtMost),
  status: VulnerabilityStatusSchema.nullable().optional(),
});

export const vulnerabilityStatusRequestSchema = z.object({
  status: VulnerabilityStatusSchema,
});

/**
 * Query of the list. `page` is 1-based; a missing filter does not narrow the
 * list. Statuses and severities are each an OR of their values.
 */
export const vulnerabilityListParamsSchema = z.object({
  page: z.number().int().min(1),
  amount: z.number().int().min(1).max(50),
  sortBy: z.string(),
  sortDirection: z.enum(["asc", "desc"]),
  search: z.string().max(VULNERABILITY_SEARCH_MAX_LENGTH).optional(),
  /** Exact key, case ignored: at most one vulnerability, where `search` is partial. */
  key: z.string().max(VULNERABILITY_KEY_MAX_LENGTH).optional(),
  statuses: z.array(VulnerabilityStatusSchema).optional(),
  severities: z.array(VulnerabilitySeveritySchema).optional(),
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * Builds the create and edit form schema with translated messages. `t` is the
 * `vulnerabilities` translator. The impact score comes from a text input, so
 * it is checked as typed text (one decimal at most, a comma read as a point)
 * and turned into a number.
 */
export const createVulnerabilityFormSchema = (t: (key: string) => string) =>
  z.object({
    title: z
      .string()
      .trim()
      .min(1, t("errors.titleRequired"))
      .max(VULNERABILITY_TITLE_MAX_LENGTH, t("errors.titleTooLong")),
    description: z
      .string()
      .trim()
      .max(VULNERABILITY_DESCRIPTION_MAX_LENGTH, t("errors.descriptionTooLong")),
    // The field holds text; a number is accepted as well, so the validated
    // number still fits the form's field type.
    impactScore: z
      .union([z.string(), z.number()])
      .transform((value) => String(value).trim())
      .pipe(
        z
          .string()
          .min(1, t("errors.impactScoreRequired"))
          .regex(IMPACT_SCORE_INPUT_PATTERN, t("errors.impactScoreFormat"))
          .transform((value) => Number(value.replace(",", ".")))
          .refine(
            (score) => score >= IMPACT_SCORE_MIN && score <= IMPACT_SCORE_MAX,
            t("errors.impactScoreRange")
          )
      ),
    status: VulnerabilityStatusSchema,
  });

// ── Response Schemas ────────────────────────────────────────────────

export const vulnerabilitySchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number(),
  title: z.string(),
  description: z.string().nullable(),
  impactScore: z.number(),
  severity: VulnerabilitySeveritySchema,
  status: VulnerabilityStatusSchema,
  createdById: z.string().nullable(),
  createdByFirstName: z.string().nullable(),
  createdByLastName: z.string().nullable(),
  createdAt: instantSchema,
  updatedAt: instantSchema,
});

// ── Inferred Types ──────────────────────────────────────────────────

export type VulnerabilityRequest = z.infer<typeof vulnerabilityRequestSchema>;
export type VulnerabilityStatusRequest = z.infer<typeof vulnerabilityStatusRequestSchema>;
export type VulnerabilityListParams = z.infer<typeof vulnerabilityListParamsSchema>;
/** What the form fields hold: the impact score is still text. */
export type VulnerabilityFormInput = z.input<ReturnType<typeof createVulnerabilityFormSchema>>;
/** What the form submits after validation. */
export type VulnerabilityFormValues = z.output<ReturnType<typeof createVulnerabilityFormSchema>>;
export type Vulnerability = z.infer<typeof vulnerabilitySchema>;
