import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";

// ── Limits (mirror the asset request on the server) ──────────────────

export const ASSET_NAME_MAX_LENGTH = 255;
export const ASSET_OWNER_ROLE_MAX_LENGTH = 100;
export const ASSET_LOCATION_MAX_LENGTH = 255;
export const ASSET_DESCRIPTION_MAX_LENGTH = 20000;
export const ASSET_RETIREMENT_REASON_MAX_LENGTH = 2000;

// ── Enum Schemas ────────────────────────────────────────────────────

/** Kalkan's asset categories, in the order its inventory counts them. */
export const AssetCategorySchema = z.enum([
  "SOFTWARE",
  "THIRD_PARTY_SERVICE",
  "INFORMATION",
  "INFRASTRUCTURE",
  "HARDWARE",
  "PHYSICAL",
  "ACCOUNT",
]);
export type AssetCategory = z.infer<typeof AssetCategorySchema>;
export const AssetCategory = AssetCategorySchema.enum;
export const ASSET_CATEGORIES: readonly AssetCategory[] = AssetCategorySchema.options;

/**
 * Kalkan's three-step scale for confidentiality, integrity and availability,
 * lowest first. Criticality uses the same scale.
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
export const AssetSortBySchema = z.enum(["key", "name", "category", "ownerRole", "status"]);
export type AssetSortBy = z.infer<typeof AssetSortBySchema>;
export const ASSET_SORT_BY: readonly AssetSortBy[] = AssetSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** Query of the asset list, which is not paged. `key` is an exact match. */
export const assetListParamsSchema = z.object({
  search: z.string().optional(),
  key: z.string().optional(),
  category: AssetCategorySchema.optional(),
  status: AssetStatusSchema.optional(),
  sortBy: AssetSortBySchema,
  sortDirection: z.enum(["asc", "desc"]),
});

/** Body of create and of the full edit. The server hands out the key on create. */
export const assetRequestSchema = z.object({
  name: z.string().min(1).max(ASSET_NAME_MAX_LENGTH),
  category: AssetCategorySchema,
  ownerRole: z.string().min(1).max(ASSET_OWNER_ROLE_MAX_LENGTH),
  location: z.string().max(ASSET_LOCATION_MAX_LENGTH).nullable(),
  confidentiality: CiaLevelSchema,
  integrity: CiaLevelSchema,
  availability: CiaLevelSchema,
  description: z.string().max(ASSET_DESCRIPTION_MAX_LENGTH).nullable(),
  status: AssetStatusSchema,
  retirementReason: z.string().max(ASSET_RETIREMENT_REASON_MAX_LENGTH).nullable(),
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

/** A risk on an asset, as the asset shows it. */
export const assetRiskSchema = z.object({
  id: z.string(),
  key: z.string(),
  title: z.string(),
  level: z.enum(["LOW", "MEDIUM", "HIGH", "CRITICAL"]),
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
  criticality: CiaLevelSchema,
  description: z.string().nullable(),
  status: AssetStatusSchema,
  retirementReason: z.string().nullable(),
  risks: z.array(assetRiskSchema),
  updatedAt: instantSchema,
});

// ── Inferred Types ──────────────────────────────────────────────────

export type AssetListParams = z.infer<typeof assetListParamsSchema>;
export type AssetRequest = z.infer<typeof assetRequestSchema>;
export type AssetFormInput = z.input<ReturnType<typeof createAssetFormSchema>>;
export type AssetFormValues = z.output<ReturnType<typeof createAssetFormSchema>>;
export type AssetRisk = z.infer<typeof assetRiskSchema>;
export type Asset = z.infer<typeof assetSchema>;
