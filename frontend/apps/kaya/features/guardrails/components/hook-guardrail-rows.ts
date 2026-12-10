/**
 * The rows of the Rules page's Hooks tab: one per hook guardrail the scope
 * delivers, in the order its events happen in a session, and the hook
 * scripts no such guardrail runs. A guardrail counts only when its file and
 * version are the scope's own, so a parent's guardrail that the scope
 * overrides is left out.
 */

import { filesForTab, type ScopeFile } from "@/features/scope/components/scope-files";

import type { GuardrailListResponse, GuardrailsTranslator } from "../schemas";
import { guardrailCards, guardrailRepositoryPath } from "./guardrail-cards";
import { guardrailFiles } from "./guardrail-files";
import { HOOK_EVENT_ORDER, hookProviders, hookSentence, hookTechnicalName } from "./hook-labels";

/** The folder the scripts a hook guardrail runs live in. */
export const HOOK_SCRIPTS_FOLDER = ".agents/hooks/";

export type HookGuardrailRow = {
  /** The guardrail's repository path, below `.agents/rules/guardrails/`. */
  path: string;
  /** "PreToolUse: Bash", or the event alone. */
  technicalName: string;
  /** When the hook runs, in plain words. */
  sentence: string;
  /** The script as the guardrail names it, relative to `.agents/hooks/`. */
  script: string;
  /** The script's repository path. */
  scriptPath: string;
  /** "Claude Code, Codex" or "Claude Code only". */
  providers: string;
  /** The event's place in a session, for the order. */
  order: number;
};

function rowOf(t: GuardrailsTranslator, guardrail: GuardrailListResponse): HookGuardrailRow | null {
  if (guardrail.type !== "HOOK" || !guardrail.event) return null;
  const script = guardrail.script ?? "";
  return {
    path: guardrailRepositoryPath(guardrail),
    technicalName: hookTechnicalName(guardrail.event, guardrail.matcher),
    sentence: hookSentence(t, guardrail.event, guardrail.matcher),
    script,
    scriptPath: `${HOOK_SCRIPTS_FOLDER}${script}`,
    providers: hookProviders(t, guardrail.providers),
    order: HOOK_EVENT_ORDER.indexOf(guardrail.event),
  };
}

/**
 * The hook guardrails among the scope's files, each joined with what the
 * server parsed from the same version, sorted by the session order of the
 * event and then by path.
 */
export function hookGuardrailRows(
  t: GuardrailsTranslator,
  files: readonly ScopeFile[],
  guardrails: readonly GuardrailListResponse[]
): HookGuardrailRow[] {
  const rows: HookGuardrailRow[] = [];
  for (const card of guardrailCards(guardrailFiles(files), guardrails)) {
    const row = card.guardrail === null ? null : rowOf(t, card.guardrail);
    if (row !== null) rows.push(row);
  }
  return rows.sort(
    (left: HookGuardrailRow, right: HookGuardrailRow) =>
      left.order - right.order || left.path.localeCompare(right.path)
  );
}

/**
 * The rows a search keeps: every term is found in one of the four cells or
 * the guardrail's path, ignoring case. An empty search keeps every row.
 */
export function filterHookGuardrailRows(
  rows: readonly HookGuardrailRow[],
  search: string
): HookGuardrailRow[] {
  const terms = search.toLowerCase().split(/\s+/).filter(Boolean);
  return rows.filter((row: HookGuardrailRow) => {
    const haystack = [row.technicalName, row.sentence, row.script, row.providers, row.path]
      .join(" ")
      .toLowerCase();
    return terms.every((term: string) => haystack.includes(term));
  });
}

/** The hook scripts of the scope that no row runs, in the scope's path order. */
export function scriptsNoHookRuns(
  files: readonly ScopeFile[],
  rows: readonly HookGuardrailRow[]
): ScopeFile[] {
  const run = new Set(rows.map((row: HookGuardrailRow) => row.scriptPath));
  return filesForTab(files, "hooks").filter((file: ScopeFile) => !run.has(file.path));
}
