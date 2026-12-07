import { describe, expect, test } from "bun:test";

import { GuardrailHookEventSchema, type GuardrailHookEvent } from "../schemas";
import {
  ANY_TOOL_ACTION,
  HOOK_EVENT_ORDER,
  HOOK_EVENT_SENTENCES,
  UNKNOWN_TOOL_ACTION,
  hookProviders,
  hookSentence,
  hookTechnicalName,
  toolAction,
} from "./hook-labels";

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
  test("every event has a sentence without technical names or brackets", () => {
    const events: readonly GuardrailHookEvent[] = GuardrailHookEventSchema.options;
    for (const event of events) {
      const sentence = hookSentence(event, "Bash");
      expect(sentence).not.toMatch(/[()[\]{}_|]/);
      expect(sentence).not.toMatch(/Bash|PreToolUse|Codex|Claude/);
      expect(sentence[0]).toBe(sentence[0]?.toUpperCase());
    }
    expect(Object.keys(HOOK_EVENT_SENTENCES)).toHaveLength(11);
  });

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
      expect(hookSentence(event as GuardrailHookEvent, "Bash")).toBe(sentence);
    }
  });

  test("the events that are not about a tool ignore the matcher", () => {
    expect(hookSentence("SESSION_START", "resume")).toBe("When a session starts");
    expect(hookSentence("SESSION_START", "Skill")).toBe("When a session starts");
    expect(hookSentence("STOP", null)).toBe("When the agent finishes its answer");
  });
});

describe("toolAction", () => {
  test("names joined in matcher order with a final or", () => {
    expect(toolAction("Bash|Read")).toBe("runs a shell command or reads a file");
    expect(toolAction("Read|Bash|WebFetch")).toBe(
      "reads a file, runs a shell command or opens a web page"
    );
  });

  test("names with the same action count once", () => {
    expect(toolAction("Edit|Write|MultiEdit")).toBe("edits or creates a file");
    expect(toolAction("Agent|spawn_agent|apply_patch")).toBe(
      "starts a helper agent or edits or creates a file"
    );
  });

  test("no matcher, an empty one or * matches anything", () => {
    expect(toolAction(null)).toBe(ANY_TOOL_ACTION);
    expect(toolAction(undefined)).toBe(ANY_TOOL_ACTION);
    expect(toolAction("")).toBe(ANY_TOOL_ACTION);
    expect(toolAction("*")).toBe(ANY_TOOL_ACTION);
    expect(hookSentence("PRE_TOOL_USE", "*")).toBe("Before the agent does anything");
    expect(hookSentence("POST_TOOL_USE", null)).toBe("After the agent does anything");
  });

  test("an unknown name and an MCP tool use another tool", () => {
    expect(toolAction("Frobnicate")).toBe(UNKNOWN_TOOL_ACTION);
    expect(toolAction("mcp__x__y")).toBe(UNKNOWN_TOOL_ACTION);
    expect(toolAction("constructor")).toBe(UNKNOWN_TOOL_ACTION);
    expect(toolAction("Bash|mcp__x__y|mcp__z__w")).toBe(
      "runs a shell command or uses another tool"
    );
  });
});

describe("hookProviders", () => {
  test("Claude Code only, both names in order, or a dash for none", () => {
    expect(hookProviders(["CLAUDE_CODE"])).toBe("Claude Code only");
    expect(hookProviders(["CLAUDE_CODE", "CODEX"])).toBe("Claude Code, Codex");
    expect(hookProviders(["CODEX"])).toBe("Codex");
    expect(hookProviders([])).toBe("-");
  });

  test("follows the server's providers whatever the matcher says", () => {
    // A Skill hook that the server says both providers run reads as both.
    expect(hookProviders(["CLAUDE_CODE", "CODEX"])).toBe("Claude Code, Codex");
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
