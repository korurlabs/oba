import { describe, expect, test } from "bun:test";
import { createTranslator } from "next-intl";

import { LOCALE, messages } from "@/lib/i18n/messages";
import en from "@/locales/en.json";

import { GuardrailHookEventSchema, type GuardrailHookEvent } from "../schemas";
import {
  HOOK_EVENT_ORDER,
  hookProviders,
  hookSentence,
  hookTechnicalName,
  toolAction,
} from "./hook-labels";

// The real English messages, so each text is checked as a reader sees it.
const t = createTranslator({ locale: LOCALE, messages, namespace: "guardrails" });

describe("hookTechnicalName", () => {
  test("the event and the matcher as written, the event alone without one", () => {
    expect(hookTechnicalName("PRE_TOOL_USE", "Bash")).toBe("PreToolUse: Bash");
    expect(hookTechnicalName("PRE_TOOL_USE", "Edit|Write")).toBe("PreToolUse: Edit|Write");
    expect(hookTechnicalName("SESSION_START", null)).toBe("SessionStart");
    expect(hookTechnicalName("SESSION_START", "")).toBe("SessionStart");
    expect(hookTechnicalName("SESSION_START", "startup")).toBe("SessionStart: startup");
  });
});

describe("hookSentence", () => {
  /** The 11 hook events, and no others, read as sentences without technical names or brackets. */
  test("every event has a sentence without technical names or brackets", () => {
    const events: readonly GuardrailHookEvent[] = GuardrailHookEventSchema.options;
    for (const event of events) {
      const sentence = hookSentence(t, event, "Bash");
      expect(sentence).not.toMatch(/[()[\]{}_|]/);
      expect(sentence).not.toMatch(/Bash|PreToolUse|Codex|Claude/);
      expect(sentence[0]).toBe(sentence[0]?.toUpperCase());
    }
    expect(Object.keys(en.guardrails.hooks.sentences)).toHaveLength(11);
  });

  /** Each hook event reads as its own plain sentence, as a newcomer understands it. */
  test("the sentences of all 11 events", () => {
    const sentences: Record<GuardrailHookEvent, string> = {
      PRE_TOOL_USE: "Before the agent runs a shell command",
      PERMISSION_REQUEST: "When the agent asks your permission before it runs a shell command",
      POST_TOOL_USE: "After the agent runs a shell command",
      SESSION_START: "When a session starts",
      USER_PROMPT_SUBMIT: "When you send a message",
      SUBAGENT_START: "When the agent starts a helper agent",
      SUBAGENT_STOP: "When a helper agent finishes",
      PRE_COMPACT: "Before the agent shortens a long conversation to make room",
      POST_COMPACT: "After the agent has shortened a long conversation",
      STOP: "When the agent finishes its answer",
      SESSION_END: "When a session ends",
    };
    for (const [event, sentence] of Object.entries(sentences)) {
      expect(hookSentence(t, event as GuardrailHookEvent, "Bash")).toBe(sentence);
    }
  });

  /** An event that is not about a tool keeps its sentence whatever the matcher says. */
  test("the events that are not about a tool ignore the matcher", () => {
    expect(hookSentence(t, "SESSION_START", "resume")).toBe("When a session starts");
    expect(hookSentence(t, "SESSION_START", "Skill")).toBe("When a session starts");
    expect(hookSentence(t, "STOP", null)).toBe("When the agent finishes its answer");
  });
});

describe("toolAction", () => {
  /** Several tools read as one list in matcher order, joined with a final or. */
  test("names joined in matcher order with a final or", () => {
    expect(toolAction(t, "Bash|Read")).toBe("runs a shell command or reads a file");
    expect(toolAction(t, "Read|Bash|WebFetch")).toBe(
      "reads a file, runs a shell command or opens a web page"
    );
  });

  /** Tools that do the same thing name that action once. */
  test("names with the same action count once", () => {
    expect(toolAction(t, "Edit|Write|MultiEdit")).toBe("edits or creates a file");
    expect(toolAction(t, "Agent|spawn_agent|apply_patch")).toBe(
      "starts a helper agent or edits or creates a file"
    );
  });

  /** A missing, empty or * matcher reads as the agent doing anything. */
  test("no matcher, an empty one or * matches anything", () => {
    expect(toolAction(t, null)).toBe("does anything");
    expect(toolAction(t, undefined)).toBe("does anything");
    expect(toolAction(t, "")).toBe("does anything");
    expect(toolAction(t, "*")).toBe("does anything");
    expect(hookSentence(t, "PRE_TOOL_USE", "*")).toBe("Before the agent does anything");
    expect(hookSentence(t, "POST_TOOL_USE", null)).toBe("After the agent does anything");
  });

  /** A tool this page has no words for, an MCP tool among them, reads as another tool. */
  test("an unknown name and an MCP tool use another tool", () => {
    expect(toolAction(t, "Frobnicate")).toBe("uses another tool");
    expect(toolAction(t, "mcp__x__y")).toBe("uses another tool");
    expect(toolAction(t, "constructor")).toBe("uses another tool");
    expect(toolAction(t, "Bash|mcp__x__y|mcp__z__w")).toBe(
      "runs a shell command or uses another tool"
    );
  });
});

describe("hookProviders", () => {
  /** The providers read Claude Code only, both names in order, or a dash for none. */
  test("Claude Code only, both names in order, or a dash for none", () => {
    expect(hookProviders(t, ["CLAUDE_CODE"])).toBe("Claude Code only");
    expect(hookProviders(t, ["CLAUDE_CODE", "CODEX"])).toBe("Claude Code, Codex");
    expect(hookProviders(t, ["CODEX"])).toBe("Codex");
    expect(hookProviders(t, [])).toBe("-");
  });

  /** The providers follow the server's answer, never the matcher. */
  test("follows the server's providers whatever the matcher says", () => {
    // A Skill hook that the server says both providers run reads as both.
    expect(hookProviders(t, ["CLAUDE_CODE", "CODEX"])).toBe("Claude Code, Codex");
  });
});

describe("HOOK_EVENT_ORDER", () => {
  test("holds every event once, in session order", () => {
    expect([...HOOK_EVENT_ORDER].sort()).toEqual([...GuardrailHookEventSchema.options].sort());
    expect(HOOK_EVENT_ORDER[0]).toBe("SESSION_START");
    expect(HOOK_EVENT_ORDER.indexOf("PRE_COMPACT")).toBeLessThan(HOOK_EVENT_ORDER.indexOf("STOP"));
    expect(HOOK_EVENT_ORDER.at(-1)).toBe("SESSION_END");
  });
});
