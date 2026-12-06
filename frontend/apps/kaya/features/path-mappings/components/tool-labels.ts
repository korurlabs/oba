/**
 * The page's words for the tools, the kinds of source and how a source
 * reaches a tool. The delivery words are fixed: shortcut, generated, reads it
 * itself and not read; every other word for a delivery stays off the page.
 */

import type { AgentTool, SourceKind, ToolDelivery } from "../schemas";

export const TOOL_LABELS: Readonly<Record<AgentTool, string>> = {
  CLAUDE_CODE: "Claude Code",
  CODEX: "Codex",
  CURSOR: "Cursor",
  GEMINI_CLI: "Gemini CLI",
};

export type LabelText = {
  label: string;
  /** One line a reader sees beside the label. */
  description: string;
};

export const DELIVERY_LABELS: Readonly<Record<ToolDelivery, LabelText>> = {
  SHORTCUT: { label: "shortcut", description: "a link to the file in .agents/" },
  GENERATED: { label: "generated", description: "Kaya writes the file in the tool's own format" },
  READS_ITSELF: { label: "reads it itself", description: "the tool finds it without help" },
  NOT_READ: { label: "not read", description: "the tool does not read it; the reason follows" },
};

export const SOURCE_KIND_LABELS: Readonly<Record<SourceKind, string>> = {
  AGENTS_FILE: "Agents file",
  RULE: "Rules",
  GUARDRAIL: "Guardrails",
  SKILL: "Skills",
  SKILL_EXTRA: "Skill extras",
  SUBAGENT: "Subagents",
  HOOK: "Hook scripts",
  SETTINGS: "Settings",
  REFERENCED: "Roles, workflows and templates",
};
