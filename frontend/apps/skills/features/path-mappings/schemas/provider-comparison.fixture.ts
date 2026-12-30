import type {
  AgentProvider,
  SourceKind,
  ProviderComparisonResponse,
  ProviderDeliveryResponse,
} from ".";

/**
 * The server's comparison rows without counts, in its order. Claude Code and
 * Codex match the server's table; Cursor and Gemini CLI follow their reads,
 * with shortened notes.
 */

function shortcut(
  provider: AgentProvider,
  path: string,
  note: string | null = null
): ProviderDeliveryResponse {
  return { provider, path, delivery: "SHORTCUT", note };
}

function generated(
  provider: AgentProvider,
  path: string,
  note: string | null = null
): ProviderDeliveryResponse {
  return { provider, path, delivery: "GENERATED", note };
}

function itself(
  provider: AgentProvider,
  path: string,
  note: string | null = null
): ProviderDeliveryResponse {
  return { provider, path, delivery: "READS_ITSELF", note };
}

function notRead(provider: AgentProvider, note: string): ProviderDeliveryResponse {
  return { provider, path: null, delivery: "NOT_READ", note };
}

const NOT_CHECKED = "not checked for this provider";
const RULES_FILE = ".codex/rules/permissions.rules";
const SETTINGS = ".claude/settings.json";
const SKILL_FILE = ".claude/skills/<name>/SKILL.md";
const HOOK_SCRIPT = ".agents/hooks/<script>";
const REFERENCED = ".agents/roles/ .agents/workflows/ .agents/templates/";

function row(
  source: string,
  kind: SourceKind,
  claudeCode: ProviderDeliveryResponse,
  codex: ProviderDeliveryResponse,
  cursor: ProviderDeliveryResponse = notRead("CURSOR", NOT_CHECKED),
  gemini: ProviderDeliveryResponse = notRead("GEMINI_CLI", NOT_CHECKED)
): ProviderComparisonResponse {
  return { source, kind, providers: [claudeCode, codex, cursor, gemini], count: null };
}

export const PROVIDER_COMPARISON_ROWS: ProviderComparisonResponse[] = [
  row(
    ".agents/AGENTS.md",
    "AGENTS_FILE",
    shortcut("CLAUDE_CODE", "AGENTS.md"),
    shortcut("CODEX", "AGENTS.md"),
    shortcut("CURSOR", "AGENTS.md"),
    shortcut("GEMINI_CLI", "AGENTS.md")
  ),
  row(
    ".agents/rules/",
    "RULE",
    shortcut("CLAUDE_CODE", ".claude/rules", "a rule with paths loads with a matching file"),
    notRead(
      "CODEX",
      "Codex has no rules folder; it reads a rule only when AGENTS.md names its path"
    ),
    itself("CURSOR", ".agents/rules/<path>.md", "when AGENTS.md names it"),
    itself("GEMINI_CLI", ".agents/rules/<path>.md", "when AGENTS.md names it")
  ),
  row(
    ".agents/rules/guardrails/<name>.md PERMISSION",
    "GUARDRAIL",
    generated("CLAUDE_CODE", SETTINGS, "permissions.allow, ask or deny"),
    generated("CODEX", RULES_FILE, "partly: COMMAND patterns that ask or deny"),
    itself("CURSOR", ".agents/rules/guardrails/<name>.md", "when AGENTS.md names it"),
    itself("GEMINI_CLI", ".agents/rules/guardrails/<name>.md", "when AGENTS.md names it")
  ),
  row(
    ".agents/rules/guardrails/<name>.md HOOK",
    "GUARDRAIL",
    generated("CLAUDE_CODE", SETTINGS, "hooks.<event>"),
    generated("CODEX", ".codex/hooks.json"),
    itself("CURSOR", ".agents/rules/guardrails/<name>.md", "when AGENTS.md names it"),
    itself("GEMINI_CLI", ".agents/rules/guardrails/<name>.md", "when AGENTS.md names it")
  ),
  row(
    ".agents/skills/<name>/",
    "SKILL",
    shortcut("CLAUDE_CODE", ".claude/skills/<name>"),
    itself("CODEX", ".agents/skills/<name>"),
    itself("CURSOR", ".agents/skills/<name>/SKILL.md"),
    itself("GEMINI_CLI", ".agents/skills/<name>/SKILL.md")
  ),
  row(
    ".agents/skills/<name>/SKILL.md allowed-tools",
    "SKILL_EXTRA",
    itself("CLAUDE_CODE", SKILL_FILE),
    notRead("CODEX", "Codex has no tool list per skill; it asks as usual")
  ),
  row(
    ".agents/skills/<name>/SKILL.md argument-hint",
    "SKILL_EXTRA",
    itself("CLAUDE_CODE", SKILL_FILE),
    notRead("CODEX", "Codex shows no argument hint")
  ),
  row(
    ".agents/skills/<name>/SKILL.md hooks",
    "SKILL_EXTRA",
    itself("CLAUDE_CODE", SKILL_FILE),
    notRead("CODEX", "Codex runs no hooks per skill")
  ),
  row(
    ".agents/skills/<name>/agents/openai.yaml",
    "SKILL_EXTRA",
    notRead("CLAUDE_CODE", "Claude Code does not read it"),
    itself("CODEX", ".agents/skills/<name>/agents/openai.yaml")
  ),
  row(
    ".claude/agents/<name>.md",
    "SUBAGENT",
    itself("CLAUDE_CODE", ".claude/agents/<name>.md"),
    notRead("CODEX", "Codex subagents are TOML files; Skills does not convert them")
  ),
  row(
    ".agents/hooks/",
    "HOOK",
    itself("CLAUDE_CODE", HOOK_SCRIPT, "scripts the HOOK guardrails run"),
    itself("CODEX", HOOK_SCRIPT, "scripts the HOOK guardrails run")
  ),
  row(
    ".claude/settings.json other keys",
    "SETTINGS",
    itself("CLAUDE_CODE", SETTINGS),
    notRead("CODEX", "Codex has no file for these settings")
  ),
  row(
    REFERENCED,
    "REFERENCED",
    itself("CLAUDE_CODE", REFERENCED, "read when a skill points to it"),
    itself("CODEX", REFERENCED, "read when a skill points to it"),
    itself("CURSOR", ".agents/templates/<path>.md"),
    itself("GEMINI_CLI", ".agents/templates/<path>.md")
  ),
];

/** The rows with the given counts, in row order; a missing entry keeps the row's null count. */
export function withCounts(counts: readonly (number | null)[]): ProviderComparisonResponse[] {
  return PROVIDER_COMPARISON_ROWS.map((entry: ProviderComparisonResponse, index: number) => ({
    ...entry,
    count: counts[index] ?? null,
  }));
}
