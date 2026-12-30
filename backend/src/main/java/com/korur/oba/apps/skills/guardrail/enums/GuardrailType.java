package com.korur.oba.apps.skills.guardrail.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The kind of protection a guardrail is, one of the two that Claude Code and Codex both enforce. A rule
 * without enforcement is a plain rule under .agents/rules/, not a guardrail.
 *
 * - PERMISSION: a {@link GuardrailDecision} on a list of Claude Code permission patterns.
 * - HOOK: a script below .agents/hooks/ that runs on a {@link GuardrailHookEvent}, for the tools a matcher
 *   names.
 */
public enum GuardrailType {
    PERMISSION,
    HOOK
}
