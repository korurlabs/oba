package com.korur.oba.apps.skills.render.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The links a provider passes to find the provider-neutral source under .agents/. Each name stands for one
 * fixed path, target and source, which {@link com.korur.oba.apps.skills.render.constant.RenderConstant}
 * keeps. No pack stores a link: {@link com.korur.oba.apps.skills.render.helper.ProviderShortcuts} decides which
 * links a release gets from the sources it delivers.
 */
public enum ProviderShortcutName {
    // AGENTS.md at the repository root, a link to .agents/AGENTS.md, which Claude Code and Codex read at start.
    ROOT_AGENTS_FILE,
    // .claude/rules, a link to ../.agents/rules, through which Claude Code loads the shared rules.
    CLAUDE_RULES
}
