package com.korur.oba.apps.skills.guardrail.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The event a {@link GuardrailType#HOOK} guardrail runs on: only the events that Claude Code and Codex
 * both raise under the same name, so one guardrail renders to both providers.
 *
 * Each constant carries the event name both providers use as the key below hooks.
 */
public enum GuardrailHookEvent {
    // Before a tool call; the matcher names the tools.
    PRE_TOOL_USE("PreToolUse"),
    // After a tool call; the matcher names the tools.
    POST_TOOL_USE("PostToolUse"),
    // When a tool call is about to ask for approval.
    PERMISSION_REQUEST("PermissionRequest"),
    // When the user submits a prompt; the matcher is ignored.
    USER_PROMPT_SUBMIT("UserPromptSubmit"),
    // When a session starts; the matcher names startup, resume, clear or compact.
    SESSION_START("SessionStart"),
    // When a session ends.
    SESSION_END("SessionEnd"),
    // When the agent finishes its answer.
    STOP("Stop"),
    // When a subagent starts.
    SUBAGENT_START("SubagentStart"),
    // When a subagent finishes.
    SUBAGENT_STOP("SubagentStop"),
    // Before the context is compacted.
    PRE_COMPACT("PreCompact"),
    // After the context is compacted.
    POST_COMPACT("PostCompact");

    private final String eventName;

    GuardrailHookEvent(String eventName) {
        this.eventName = eventName;
    }

    /**
     * The event name in .claude/settings.json and .codex/hooks.json.
     *
     * @return the event name, such as PreToolUse
     */
    public String getEventName() {
        return eventName;
    }
}
