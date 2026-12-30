package com.korur.oba.apps.skills.render.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The kind a delivered path belongs to, which decides the table that stores it and the folder it is
 * rendered into. Every file below a skill directory is {@link #SKILL}; the skill folder mapping then
 * decides which part it is. {@link #SKILL_LINK} is the link .claude/skills/name, which is rendered from
 * the skill and never stored. {@link #PROVIDER_SHORTCUT} is one of the fixed links AGENTS.md and .claude/rules
 * into .agents/, named by {@link ProviderShortcutName}; it is derived in a release, never stored, and
 * {@link com.korur.oba.apps.skills.render.helper.ProviderShortcuts} decides which links a release gets.
 * {@link #PROVIDER_GENERATED_FILE} is a file Skills writes in a provider's own format, .codex/hooks.json or
 * .codex/rules/permissions.rules, named by {@link ProviderGeneratedFileName}; like a provider shortcut it is generated in a release,
 * never stored, by {@link com.korur.oba.apps.skills.render.helper.CodexFiles}.
 * {@link #GUARDRAIL} lies below the rules folder, in .agents/rules/guardrails/, but is its own kind and
 * never a {@link #RULE}.
 */
public enum FileKind {
    AGENTS_FILE,
    RULE,
    GUARDRAIL,
    CONVENTION,
    ROLE,
    WORKFLOW,
    TEMPLATE,
    HOOK,
    SUBAGENT,
    SETTINGS,
    SKILL,
    SKILL_LINK,
    PROVIDER_SHORTCUT,
    PROVIDER_GENERATED_FILE
}
