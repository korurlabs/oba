/**
 * The providers' product names, which stay the same in every language. The
 * words for the kinds of source and for how a source reaches a provider are in
 * the `pathMappings` messages; the delivery words are fixed: shortcut,
 * generated, reads it itself and not read; every other word for a delivery
 * stays off the page.
 */

import type { AgentProvider } from "../schemas";

export const PROVIDER_LABELS: Readonly<Record<AgentProvider, string>> = {
  CLAUDE_CODE: "Claude Code",
  CODEX: "Codex",
  CURSOR: "Cursor",
  GEMINI_CLI: "Gemini CLI",
};
