/**
 * The Permissions and Hooks lists as cards: each guardrail file of the scope
 * joined with what the server parsed from it, the words the cards use, the
 * cards of one type, and the search. A card shows the patterns as their
 * author wrote them, never a provider's spelling: the spelling per provider
 * is on the detail page.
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

/** One card: a guardrail file and what the server parsed from it, null until it has. */
export type GuardrailCardData = {
  file: ScopeFile;
  guardrail: GuardrailListResponse | null;
};

/** The versions that hold the files, each once: the versions whose guardrails a list reads. */
export function versionIdsOf(files: readonly ScopeFile[]): string[] {
  return [...new Set(files.map((file: ScopeFile) => file.versionId))];
}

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
 * The cards a type's page lists: those of the type, and those whose type is
 * not known, such as a draft not parsed yet, so that no file vanishes from
 * both pages.
 */
export function cardsOfType(
  cards: readonly GuardrailCardData[],
  type: GuardrailType
): GuardrailCardData[] {
  return cards.filter(
    (card: GuardrailCardData) => card.guardrail === null || card.guardrail.type === type
  );
}

/**
 * The cards whose path, name, description, patterns, matcher or script
 * contain the search, ignoring case.
 */
export function filterGuardrailCards(
  cards: readonly GuardrailCardData[],
  search: string
): GuardrailCardData[] {
  const needle = search.trim().toLowerCase();
  return cards.filter((card: GuardrailCardData) => {
    const { guardrail } = card;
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
