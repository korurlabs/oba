import { z } from "zod";

// ── Enum Schemas ───────────────────────────────────────────────────
/** The AI tools the page compares, in the server's order, which is also the column order. */
export const AgentToolSchema = z.enum(["CLAUDE_CODE", "CODEX", "CURSOR", "GEMINI_CLI"]);
export type AgentTool = z.infer<typeof AgentToolSchema>;
export const AgentTool = AgentToolSchema.enum;

/** What a tool-neutral source under `.agents/` is, one value per group of rows. */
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
 * How a source reaches a tool: a link to the file in `.agents/`, a file Kaya
 * writes in the tool's own format, the tool finding it by itself, or not at all.
 */
export const ToolDeliverySchema = z.enum(["SHORTCUT", "GENERATED", "READS_ITSELF", "NOT_READ"]);
export type ToolDelivery = z.infer<typeof ToolDeliverySchema>;
export const ToolDelivery = ToolDeliverySchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────
/** `GET /path-mappings/comparison`: the scope's versions, 0 to 20; none gives the rows without counts. */
export const pathMappingQueryRequestSchema = z.object({
  versionId: z.array(z.string().min(1)).max(20),
});

// ── Response Schemas ────────────────────────────────────────────────
/** How one source reaches one tool. `path` is null exactly when the tool does not read it; `note` then says why. */
export const toolDeliveryResponseSchema = z.object({
  tool: AgentToolSchema,
  path: z.string().nullish(),
  delivery: ToolDeliverySchema,
  note: z.string().nullish(),
});

/**
 * One source and how it reaches every tool, one entry per tool in the server's
 * order. `count` is the number of its files in the scope; null when no version
 * is named or when the source is a part of a file, such as a SKILL.md key.
 */
export const toolComparisonResponseSchema = z.object({
  source: z.string(),
  kind: SourceKindSchema,
  tools: z.array(toolDeliveryResponseSchema),
  count: z.number().int().nullish(),
});

// ── Inferred Types ──────────────────────────────────────────────────
export type PathMappingQueryRequest = z.infer<typeof pathMappingQueryRequestSchema>;
export type ToolDeliveryResponse = z.infer<typeof toolDeliveryResponseSchema>;
export type ToolComparisonResponse = z.infer<typeof toolComparisonResponseSchema>;
