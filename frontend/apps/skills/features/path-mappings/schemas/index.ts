import { z } from "zod";

// ── Enum Schemas ───────────────────────────────────────────────────
/** The providers the page compares, in the server's order, which is also the column order. */
export const AgentProviderSchema = z.enum(["CLAUDE_CODE", "CODEX", "CURSOR", "GEMINI_CLI"]);
export type AgentProvider = z.infer<typeof AgentProviderSchema>;
export const AgentProvider = AgentProviderSchema.enum;

/** What a provider-neutral source under `.agents/` is, one value per group of rows. */
export const SourceKindSchema = z.enum([
  "AGENTS_FILE",
  "RULE",
  "GUARDRAIL",
  "SKILL",
  "SKILL_EXTRA",
  "SUBAGENT",
  "HOOK",
  "SETTINGS",
  "REFERENCED",
]);
export type SourceKind = z.infer<typeof SourceKindSchema>;
export const SourceKind = SourceKindSchema.enum;

/**
 * How a source reaches a provider: a link to the file in `.agents/`, a file Skills
 * writes in the provider's own format, the provider finding it by itself, or not at all.
 */
export const ProviderDeliveryMethodSchema = z.enum([
  "SHORTCUT",
  "GENERATED",
  "READS_ITSELF",
  "NOT_READ",
]);
export type ProviderDeliveryMethod = z.infer<typeof ProviderDeliveryMethodSchema>;
export const ProviderDeliveryMethod = ProviderDeliveryMethodSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────
/** `GET /path-mappings/comparison`: the scope's versions, 0 to 20; none gives the rows without counts. */
export const pathMappingQueryRequestSchema = z.object({
  versionId: z.array(z.string().min(1)).max(20),
});

// ── Response Schemas ────────────────────────────────────────────────
/** How one source reaches one provider. `path` is null exactly when the provider does not read it; `note` then says why. */
export const providerDeliveryResponseSchema = z.object({
  provider: AgentProviderSchema,
  path: z.string().nullish(),
  delivery: ProviderDeliveryMethodSchema,
  note: z.string().nullish(),
});

/**
 * One source and how it reaches every provider, one entry per provider in the server's
 * order. `count` is the number of its files in the scope; null when no version
 * is named or when the source is a part of a file, such as a SKILL.md key.
 */
export const providerComparisonResponseSchema = z.object({
  source: z.string(),
  kind: SourceKindSchema,
  providers: z.array(providerDeliveryResponseSchema),
  count: z.number().int().nullish(),
});

// ── Inferred Types ──────────────────────────────────────────────────
export type PathMappingQueryRequest = z.infer<typeof pathMappingQueryRequestSchema>;
export type ProviderDeliveryResponse = z.infer<typeof providerDeliveryResponseSchema>;
export type ProviderComparisonResponse = z.infer<typeof providerComparisonResponseSchema>;
