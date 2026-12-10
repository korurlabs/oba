import type { useTranslations } from "next-intl";
import { z } from "zod";

import { AgentProviderSchema } from "@/features/path-mappings/schemas";

// ── Enum Schemas ───────────────────────────────────────────────────
/** What a guardrail protects against, from its frontmatter. */
export const GuardrailCategorySchema = z.enum(["SECURITY", "LANGUAGE", "QUALITY", "DATA", "OTHER"]);
export type GuardrailCategory = z.infer<typeof GuardrailCategorySchema>;
export const GuardrailCategory = GuardrailCategorySchema.enum;

/** A PERMISSION decides on patterns; a HOOK runs a script on an event. */
export const GuardrailTypeSchema = z.enum(["PERMISSION", "HOOK"]);
export type GuardrailType = z.infer<typeof GuardrailTypeSchema>;
export const GuardrailType = GuardrailTypeSchema.enum;

/** What the patterns of a PERMISSION name: shell commands, file paths or web domains. */
export const PermissionGuardTypeSchema = z.enum(["COMMAND", "FILE", "DOMAIN"]);
export type PermissionGuardType = z.infer<typeof PermissionGuardTypeSchema>;
export const PermissionGuardType = PermissionGuardTypeSchema.enum;

export const GuardrailDecisionSchema = z.enum(["ALLOW", "ASK", "DENY"]);
export type GuardrailDecision = z.infer<typeof GuardrailDecisionSchema>;
export const GuardrailDecision = GuardrailDecisionSchema.enum;

/** The hook events Claude Code and Codex both have. */
export const GuardrailHookEventSchema = z.enum([
  "PRE_TOOL_USE",
  "POST_TOOL_USE",
  "PERMISSION_REQUEST",
  "USER_PROMPT_SUBMIT",
  "SESSION_START",
  "SESSION_END",
  "STOP",
  "SUBAGENT_START",
  "SUBAGENT_STOP",
  "PRE_COMPACT",
  "POST_COMPACT",
]);
export type GuardrailHookEvent = z.infer<typeof GuardrailHookEventSchema>;
export const GuardrailHookEvent = GuardrailHookEventSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────
/** The guardrails of one to 20 versions. */
export const guardrailQueryRequestSchema = z.object({
  versionId: z.array(z.string().min(1)).min(1).max(20),
});

// ── Response Schemas ────────────────────────────────────────────────
/**
 * A guardrail of one version, without its content. `path` is below
 * `.agents/rules/guardrails/`. A PERMISSION has a guard type, a decision and
 * its patterns as written; a HOOK has an event, an optional matcher and a
 * script, and no patterns.
 */
export const guardrailListResponseSchema = z.object({
  id: z.string(),
  versionId: z.string(),
  path: z.string(),
  name: z.string(),
  category: GuardrailCategorySchema,
  description: z.string().nullish(),
  type: GuardrailTypeSchema,
  guardType: PermissionGuardTypeSchema.nullish(),
  decision: GuardrailDecisionSchema.nullish(),
  patterns: z.array(z.string()),
  event: GuardrailHookEventSchema.nullish(),
  /** Tool names joined by `|`; null runs the hook for every tool. */
  matcher: z.string().nullish(),
  /** Relative to `.agents/hooks/`. */
  script: z.string().nullish(),
  /**
   * The providers that run a HOOK, as the server's renderers decide; empty
   * for a PERMISSION. Only the list sends it.
   */
  providers: z.array(AgentProviderSchema),
  sizeBytes: z.number(),
});

/**
 * What one provider gets for one pattern: its spelling in `entries` and the file
 * and section that hold them, or no entries and the `reason` when the provider
 * cannot express the pattern.
 */
export const guardrailProviderSpellingSchema = z.object({
  entries: z.array(z.string()),
  file: z.string().nullish(),
  /** Such as `permissions.deny`; null for Codex rules and when not mapped. */
  section: z.string().nullish(),
  reason: z.string().nullish(),
});

/** One pattern as written (a HOOK's matcher, `*` without one) and what each provider gets for it. */
export const guardrailPatternMappingSchema = z.object({
  pattern: z.string(),
  claudeCode: guardrailProviderSpellingSchema,
  codex: guardrailProviderSpellingSchema,
});

/**
 * A guardrail in full: the list fields but the providers, which the
 * per-pattern mappings show, and the file as stored.
 */
export const guardrailDetailResponseSchema = guardrailListResponseSchema
  .omit({
    providers: true,
  })
  .extend({
    mappings: z.array(guardrailPatternMappingSchema),
    content: z.string(),
    createdAt: z.string(),
    updatedAt: z.string(),
  });

/** The translator of the `guardrails` messages, which word the guardrail pages and the Hooks tab. */
export type GuardrailsTranslator = ReturnType<typeof useTranslations<"guardrails">>;

// ── Inferred Types ──────────────────────────────────────────────────
export type GuardrailQueryRequest = z.infer<typeof guardrailQueryRequestSchema>;
export type GuardrailListResponse = z.infer<typeof guardrailListResponseSchema>;
export type GuardrailProviderSpelling = z.infer<typeof guardrailProviderSpellingSchema>;
export type GuardrailPatternMapping = z.infer<typeof guardrailPatternMappingSchema>;
export type GuardrailDetailResponse = z.infer<typeof guardrailDetailResponseSchema>;
