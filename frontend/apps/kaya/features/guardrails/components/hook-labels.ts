/**
 * The words the Rules page's Hooks tab uses for a hook guardrail: its
 * technical name as the providers' settings spell it, a sentence that says
 * when it runs in words a newcomer understands, and the providers that run
 * it. Which providers run a hook is the server's answer, never decided here,
 * so this file holds no list of the tools a provider lacks.
 */

import { PROVIDER_LABELS } from "@/features/path-mappings/components/provider-labels";
import type { AgentProvider } from "@/features/path-mappings/schemas";

import type { GuardrailHookEvent } from "../schemas";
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

/** Where a tool event's sentence takes the action its matcher names. */
const ACTION = "{action}";

/**
 * When each event happens. The three tool events name what the agent does,
 * from the matcher; every other event ignores the matcher.
 */
export const HOOK_EVENT_SENTENCES: Readonly<Record<GuardrailHookEvent, string>> = {
  PRE_TOOL_USE: `Before the agent ${ACTION}`,
  PERMISSION_REQUEST: `When the agent asks your permission before it ${ACTION}`,
  POST_TOOL_USE: `After the agent ${ACTION}`,
  SESSION_START: "When a session starts",
  USER_PROMPT_SUBMIT: "When you send a message",
  SUBAGENT_START: "When the agent starts a helper agent",
  SUBAGENT_STOP: "When a helper agent finishes",
  PRE_COMPACT: "Before the agent shortens a long conversation to make room",
  POST_COMPACT: "After the agent has shortened a long conversation",
  STOP: "When the agent finishes its answer",
  SESSION_END: "When a session ends",
};

/** What the agent does when it calls a tool, by the tool's name in a matcher. */
export const TOOL_ACTIONS: Readonly<Record<string, string>> = {
  Bash: "runs a shell command",
  Edit: "edits or creates a file",
  Write: "edits or creates a file",
  MultiEdit: "edits or creates a file",
  NotebookEdit: "edits or creates a file",
  apply_patch: "edits or creates a file",
  Read: "reads a file",
  WebFetch: "opens a web page",
  WebSearch: "searches the web",
  Skill: "uses a skill",
  SendMessage: "sends a message to another agent",
  Agent: "starts a helper agent",
  spawn_agent: "starts a helper agent",
};

/** The action of a matcher that names no tool, or every tool. */
export const ANY_TOOL_ACTION = "does anything";

/** The action of a tool name this page has no words for, an MCP tool among them. */
export const UNKNOWN_TOOL_ACTION = "uses another tool";

const MATCH_ALL = "*";

/** Words joined as a list: "a", "a or b", "a, b or c". */
function joinWithOr(words: readonly string[]): string {
  if (words.length <= 1) return words[0] ?? "";
  return `${words.slice(0, -1).join(", ")} or ${words.at(-1)}`;
}

/**
 * What the agent does on a tool event, from the matcher: the action of each
 * `|`-separated name in matcher order, each once. A matcher that is missing,
 * empty or `*`, or that holds `*` among its names, matches every tool.
 */
export function toolAction(matcher: string | null | undefined): string {
  const names = (matcher ?? "")
    .split("|")
    .map((name: string) => name.trim())
    .filter((name: string) => name !== "");
  if (names.length === 0 || names.includes(MATCH_ALL)) return ANY_TOOL_ACTION;
  const actions: string[] = [];
  for (const name of names) {
    const action = Object.hasOwn(TOOL_ACTIONS, name) ? TOOL_ACTIONS[name] : undefined;
    const words = action ?? UNKNOWN_TOOL_ACTION;
    if (!actions.includes(words)) actions.push(words);
  }
  return joinWithOr(actions);
}

/** When a hook runs, as a sentence without technical names: "Before the agent runs a shell command". */
export function hookSentence(
  event: GuardrailHookEvent,
  matcher: string | null | undefined
): string {
  const sentence = HOOK_EVENT_SENTENCES[event];
  return sentence.includes(ACTION) ? sentence.replace(ACTION, toolAction(matcher)) : sentence;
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

const CLAUDE_CODE_ONLY = "Claude Code only";
const NO_PROVIDER = "-";

/**
 * The providers that run a hook, as the server sends them: "Claude Code only"
 * when Claude Code alone does, else their names in the given order.
 */
export function hookProviders(providers: readonly AgentProvider[]): string {
  if (providers.length === 0) return NO_PROVIDER;
  if (providers.length === 1 && providers[0] === "CLAUDE_CODE") return CLAUDE_CODE_ONLY;
  return providers.map((provider: AgentProvider) => PROVIDER_LABELS[provider]).join(", ");
}
