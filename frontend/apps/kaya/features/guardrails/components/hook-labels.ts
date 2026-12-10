/**
 * The words the Rules page's Hooks tab uses for a hook guardrail: its
 * technical name as the providers' settings spell it, a sentence that says
 * when it runs in words a newcomer understands, and the providers that run
 * it. Which providers run a hook is the server's answer, never decided here,
 * so this file holds no list of the tools a provider lacks.
 */

import { PROVIDER_LABELS } from "@/features/path-mappings/components/provider-labels";
import type { AgentProvider } from "@/features/path-mappings/schemas";

import type { GuardrailHookEvent, GuardrailsTranslator } from "../schemas";
import { HOOK_EVENT_LABELS } from "./guardrail-cards";

/** The events in the order they happen in a session, the order the tab lists hooks in. */
export const HOOK_EVENT_ORDER: readonly GuardrailHookEvent[] = [
  "SESSION_START",
  "USER_PROMPT_SUBMIT",
  "PRE_TOOL_USE",
  "PERMISSION_REQUEST",
  "POST_TOOL_USE",
  "SUBAGENT_START",
  "SUBAGENT_STOP",
  "PRE_COMPACT",
  "POST_COMPACT",
  "STOP",
  "SESSION_END",
];

/**
 * What the agent does when it calls a tool, by the tool's name in a matcher:
 * the message below `hooks.actions`. A matcher that names no tool, or every
 * tool, reads `any`; a tool name this page has no words for, an MCP tool
 * among them, reads `unknown`.
 */
type ToolAction =
  | "shell"
  | "editFile"
  | "readFile"
  | "openPage"
  | "searchWeb"
  | "useSkill"
  | "sendMessage"
  | "startAgent";

const TOOL_ACTIONS: Readonly<Record<string, ToolAction>> = {
  Bash: "shell",
  Edit: "editFile",
  Write: "editFile",
  MultiEdit: "editFile",
  NotebookEdit: "editFile",
  apply_patch: "editFile",
  Read: "readFile",
  WebFetch: "openPage",
  WebSearch: "searchWeb",
  Skill: "useSkill",
  SendMessage: "sendMessage",
  Agent: "startAgent",
  spawn_agent: "startAgent",
};

const MATCH_ALL = "*";

/** Words joined as a list: "a", "a or b", "a, b or c". */
function joinWithOr(t: GuardrailsTranslator, words: readonly string[]): string {
  if (words.length <= 1) return words[0] ?? "";
  return t("hooks.or", { rest: words.slice(0, -1).join(", "), last: words.at(-1) ?? "" });
}

/**
 * What the agent does on a tool event, from the matcher: the action of each
 * `|`-separated name in matcher order, each once. A matcher that is missing,
 * empty or `*`, or that holds `*` among its names, matches every tool.
 */
export function toolAction(t: GuardrailsTranslator, matcher: string | null | undefined): string {
  const names = (matcher ?? "")
    .split("|")
    .map((name: string) => name.trim())
    .filter((name: string) => name !== "");
  if (names.length === 0 || names.includes(MATCH_ALL)) return t("hooks.actions.any");
  const actions: string[] = [];
  for (const name of names) {
    const action = Object.hasOwn(TOOL_ACTIONS, name) ? TOOL_ACTIONS[name] : undefined;
    const words = t(`hooks.actions.${action ?? "unknown"}`);
    if (!actions.includes(words)) actions.push(words);
  }
  return joinWithOr(t, actions);
}

/**
 * When a hook runs, as a sentence without technical names: "Before the agent
 * runs a shell command". The three tool events name what the agent does,
 * from the matcher; every other event's sentence leaves the action out.
 */
export function hookSentence(
  t: GuardrailsTranslator,
  event: GuardrailHookEvent,
  matcher: string | null | undefined
): string {
  return t(`hooks.sentences.${event}`, { action: toolAction(t, matcher) });
}

/**
 * The hook as the providers' settings name it: the event and the matcher as
 * written ("PreToolUse: Bash"), the event alone without a matcher.
 */
export function hookTechnicalName(
  event: GuardrailHookEvent,
  matcher: string | null | undefined
): string {
  const label = HOOK_EVENT_LABELS[event];
  return matcher ? `${label}: ${matcher}` : label;
}

const NO_PROVIDER = "-";

/**
 * The providers that run a hook, as the server sends them: "Claude Code only"
 * when Claude Code alone does, else their names in the given order.
 */
export function hookProviders(
  t: GuardrailsTranslator,
  providers: readonly AgentProvider[]
): string {
  if (providers.length === 0) return NO_PROVIDER;
  if (providers.length === 1 && providers[0] === "CLAUDE_CODE") return t("hooks.claudeCodeOnly");
  return providers.map((provider: AgentProvider) => PROVIDER_LABELS[provider]).join(", ");
}
