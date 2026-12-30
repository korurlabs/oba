package com.korur.oba.apps.skills.render.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The files Skills writes in a provider's own format, because the provider cannot read the provider-neutral source
 * under .agents/ or .claude/settings.json. Each name stands for one fixed path and source, which
 * {@link com.korur.oba.apps.skills.render.constant.RenderConstant} keeps. No pack stores such a file:
 * {@link com.korur.oba.apps.skills.render.helper.CodexFiles} writes it in every release whose settings
 * give something to translate.
 */
public enum ProviderGeneratedFileName {
    // .codex/hooks.json, the hooks of .claude/settings.json in the shape Codex reads.
    CODEX_HOOKS,
    // .codex/rules/permissions.rules, the Bash permissions of .claude/settings.json and the guardrails' deny rules
    // as Codex exec policy rules.
    CODEX_RULES
}
