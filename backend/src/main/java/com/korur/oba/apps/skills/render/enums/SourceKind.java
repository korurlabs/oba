package com.korur.oba.apps.skills.render.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The kind of a provider-neutral source in a row of the provider comparison, the left column of the path mapping
 * page. Each row of {@link com.korur.oba.apps.skills.render.helper.ProviderComparisons} has one, so a reader can
 * filter the rows by what the source is.
 *
 * - AGENTS_FILE: .agents/AGENTS.md, the shared instructions.
 * - RULE: the rules under .agents/rules/.
 * - GUARDRAIL: the deny rules of the guardrails under .agents/rules/guardrails/.
 * - SKILL: a skill folder under .agents/skills/.
 * - SKILL_EXTRA: a part of a skill only some providers read: a frontmatter key of SKILL.md or agents/openai.yaml.
 * - SUBAGENT: a subagent under .claude/agents/.
 * - HOOK: the hook scripts under .agents/hooks/.
 * - SETTINGS: a part of .claude/settings.json.
 * - REFERENCED: roles, workflows and templates, which a provider opens only when a file points to them.
 */
public enum SourceKind {
    AGENTS_FILE,
    RULE,
    GUARDRAIL,
    SKILL,
    SKILL_EXTRA,
    SUBAGENT,
    HOOK,
    SETTINGS,
    REFERENCED
}
