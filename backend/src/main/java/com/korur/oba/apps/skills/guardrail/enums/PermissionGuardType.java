package com.korur.oba.apps.skills.guardrail.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * What the patterns of a {@link GuardrailType#PERMISSION} guardrail guard. The patterns are written
 * provider-neutral, and each provider's spelling of them follows from this type, so one guardrail guards one
 * kind of access.
 *
 * - COMMAND: shell commands, in Claude Code's Bash pattern language.
 * - FILE: file paths, as gitignore patterns; Claude Code guards both reading and editing them.
 * - DOMAIN: exact host names that a web fetch may reach.
 */
public enum PermissionGuardType {
    COMMAND,
    FILE,
    DOMAIN
}
