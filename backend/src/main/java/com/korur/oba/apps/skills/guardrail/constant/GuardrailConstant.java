package com.korur.oba.apps.skills.guardrail.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Field names, limits and error value keys of the guardrail domain.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GuardrailConstant {

    private GuardrailConstant() {
    }

    // --- Entity fields (specifications and sorting) ---
    public static final String FIELD_ID = "id";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_VERSION_ID = "versionId";
    public static final String FIELD_NAME = "name";

    // --- Error value keys ---
    public static final String FIELD_GUARDRAIL_ID = "guardrailId";

    // --- File limits, which the parse holds a guardrail file to ---
    // The file name without .md: lower case letters, digits and hyphens, starting with a letter or digit.
    public static final String NAME_PATTERN = "^[a-z0-9][a-z0-9-]{0,59}$";
    public static final int NAME_MAX_LENGTH = 60;
    public static final int BODY_MAX_CHARACTERS = 4000;
    // A PERMISSION guardrail names 1 to 20 provider-neutral patterns, each at most 500 characters.
    public static final int PATTERNS_MAX = 20;
    public static final int PATTERN_MAX_LENGTH = 500;
    // A pattern is written provider-neutral, so one already in a provider's spelling, such as Bash(git push) or an
    // mcp__ tool name, is refused: the release would spell it a second time.
    public static final String PROVIDER_SPELLING_PATTERN = "^(?:[A-Z][A-Za-z0-9]*\\(.*\\)|mcp__.*)$";
    // A DOMAIN pattern is an exact lower-case host name: no scheme, path, port or wildcard, so every provider
    // reads it as the same single host.
    public static final String DOMAIN_PATTERN = "^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$";
    public static final int DOMAIN_MAX_LENGTH = 253;
    // A HOOK matcher holds only the characters Claude Code and Codex both read as an exact tool list, so
    // neither provider falls back to a regex: names joined by |, or * or empty for every tool.
    public static final String MATCHER_PATTERN = "^[A-Za-z0-9_|*]{0,200}$";
    public static final int MATCHER_MAX_LENGTH = 200;
    // A HOOK script is a path below .agents/hooks/: relative, without .. and ending in .sh or .py, so a
    // rendered command can never leave the hooks directory.
    public static final String SCRIPT_PATTERN = "^(?!.*\\.\\.)[A-Za-z0-9_-][A-Za-z0-9_./-]{0,496}\\.(sh|py)$";
    public static final int SCRIPT_MAX_LENGTH = 500;
    // A guardrail's path below .agents/rules/guardrails/ is its name with this suffix.
    public static final String FILE_SUFFIX = ".md";

    // --- Request limits ---
    public static final int VERSION_IDS_MAX = 20;
    public static final String VERSION_IDS_SIZE_MESSAGE = "must name 1 to 20 version ids";
}
