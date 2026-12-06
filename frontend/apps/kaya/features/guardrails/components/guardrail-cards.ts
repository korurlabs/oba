/**
 * The Guardrails list as cards: each guardrail file of the scope joined with
 * what the server parsed from it, the words the cards use, and the search and
 * type filter. A card shows the patterns as their author wrote them, never a
 * provider's spelling: the spelling per provider is on the detail page.
 */

import type { ScopeFile } from "@/features/scope/components/scope-files";

import type {
  GuardrailDecision,
  GuardrailHookEvent,
  GuardrailListResponse,
  GuardrailType,
  PermissionGuardType,
} from "../schemas";
import { GUARDRAILS_FOLDER } from "./guardrail-files";

/** A card lists at most this many patterns, then says how many more there are. */
export const CARD_PATTERNS_MAX = 5;

export const GUARDRAIL_TYPE_LABELS: Readonly<Record<GuardrailType, string>> = {
  PERMISSION: "Permission",
  HOOK: "Hook",
};

export const GUARD_TYPE_LABELS: Readonly<Record<PermissionGuardType, string>> = {
  COMMAND: "Command",
  FILE: "File",
  DOMAIN: "Domain",
};

export const DECISION_LABELS: Readonly<Record<GuardrailDecision, string>> = {
  ALLOW: "Allow",
  ASK: "Ask",
  DENY: "Deny",
};

/** The event names as Claude Code and Codex spell them in their hook settings. */
export const HOOK_EVENT_LABELS: Readonly<Record<GuardrailHookEvent, string>> = {
  PRE_TOOL_USE: "PreToolUse",
  POST_TOOL_USE: "PostToolUse",
  PERMISSION_REQUEST: "PermissionRequest",
  USER_PROMPT_SUBMIT: "UserPromptSubmit",
  SESSION_START: "SessionStart",
  SESSION_END: "SessionEnd",
  STOP: "Stop",
  SUBAGENT_START: "SubagentStart",
  SUBAGENT_STOP: "SubagentStop",
  PRE_COMPACT: "PreCompact",
  POST_COMPACT: "PostCompact",
};

/** The type filter of the list; ALL shows every guardrail. */
export const GUARDRAIL_TYPE_FILTERS = ["ALL", "PERMISSION", "HOOK"] as const;
export type GuardrailTypeFilter = (typeof GUARDRAIL_TYPE_FILTERS)[number];

export const TYPE_FILTER_LABELS: Readonly<Record<GuardrailTypeFilter, string>> = {
  ALL: "All",
  ...GUARDRAIL_TYPE_LABELS,
};

/** One card: a guardrail file and what the server parsed from it, null until it has. */
export type GuardrailCardData = {
  file: ScopeFile;
  guardrail: GuardrailListResponse | null;
};

/** The repository path of a parsed guardrail, whose own `path` is below the guardrails folder. */
export function guardrailRepositoryPath(guardrail: GuardrailListResponse): string {
  return `${GUARDRAILS_FOLDER}${guardrail.path}`;
}

/**
 * The files in the scope's order, each with its parsed guardrail of the same
 * version; a file the server has not parsed, such as one of an unsaved draft,
 * keeps a null guardrail and shows its path only.
 */
export function guardrailCards(
  files: readonly ScopeFile[],
  guardrails: readonly GuardrailListResponse[]
): GuardrailCardData[] {
  const byKey = new Map<string, GuardrailListResponse>();
  for (const guardrail of guardrails) {
    byKey.set(`${guardrail.versionId}\n${guardrailRepositoryPath(guardrail)}`, guardrail);
  }
  return files.map((file: ScopeFile) => ({
    file,
    guardrail: byKey.get(`${file.versionId}\n${file.path}`) ?? null,
  }));
}

/** The card's title: the guardrail's name, or the file name while it is not parsed. */
export function cardTitle(card: GuardrailCardData): string {
  if (card.guardrail !== null) return card.guardrail.name;
  const last = card.file.path.split("/").pop() ?? card.file.path;
  return last.endsWith(".md") ? last.slice(0, -".md".length) : last;
}

/** The first patterns a card lists and how many it leaves out. */
export function cardPatterns(patterns: readonly string[]): { shown: string[]; more: number } {
  return {
    shown: patterns.slice(0, CARD_PATTERNS_MAX),
    more: Math.max(0, patterns.length - CARD_PATTERNS_MAX),
  };
}

/**
 * The cards of the chosen type whose path, name, description, patterns,
 * matcher or script contain the search, ignoring case. A file not yet parsed
 * has no type, so only All keeps it.
 */
export function filterGuardrailCards(
  cards: readonly GuardrailCardData[],
  search: string,
  type: GuardrailTypeFilter
): GuardrailCardData[] {
  const needle = search.trim().toLowerCase();
  return cards.filter((card: GuardrailCardData) => {
    const { guardrail } = card;
    if (type !== "ALL" && guardrail?.type !== type) return false;
    if (needle === "") return true;
    const texts = [card.file.path];
    if (guardrail !== null) {
      texts.push(guardrail.name, ...guardrail.patterns);
      if (guardrail.description) texts.push(guardrail.description);
      if (guardrail.matcher) texts.push(guardrail.matcher);
      if (guardrail.script) texts.push(guardrail.script);
    }
    return texts.some((text: string) => text.toLowerCase().includes(needle));
  });
}
