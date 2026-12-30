package com.korur.oba.apps.skills.render.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.skills.render.enums.ProviderGeneratedFileName;
import com.korur.oba.apps.skills.render.enums.ProviderShortcutName;

/**
 * Delivery folders, frontmatter keys, skill folder names, error value keys and refusal reasons of the
 * render domain. What each provider reads, and the links it needs, are in {@link ClaudeCodePathConstant},
 * {@link CodexPathConstant} and {@link GeminiCliPathConstant}; Cursor needs no text of its own.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class RenderConstant {

    private RenderConstant() {
    }

    // --- Error value keys ---
    public static final String FIELD_PATH = "path";
    public static final String FIELD_REASON = "reason";
    public static final String FIELD_VIOLATIONS = "violations";

    // --- Delivery folders and files, from the repository root ---
    public static final String AGENTS_FILE = "AGENTS.md";
    public static final String AGENTS_DIRECTORY_FILE = ".agents/AGENTS.md";
    public static final String RULES_FOLDER = ".agents/rules/";
    public static final String GUARDRAILS_FOLDER = ".agents/rules/guardrails/";
    public static final String ROLES_FOLDER = ".agents/roles/";
    public static final String WORKFLOWS_FOLDER = ".agents/workflows/";
    public static final String TEMPLATES_FOLDER = ".agents/templates/";
    public static final String HOOKS_FOLDER = ".agents/hooks/";
    public static final String SKILLS_FOLDER = ".agents/skills/";
    public static final String SUBAGENTS_FOLDER = ".claude/agents/";
    public static final String CLAUDE_SKILLS_FOLDER = ".claude/skills/";
    public static final String SKILL_LINK_TARGET_PREFIX = "../../.agents/skills/";
    public static final String SETTINGS_FILE = ".claude/settings.json";
    public static final String CONVENTIONS_FOLDER = "docs/private/conventions/";
    public static final String MOUNT_CONVENTIONS_FOLDER = "docs/private/conventions/projects/";
    public static final String SKILL_FILE = "SKILL.md";
    public static final String PATH_SEPARATOR = "/";
    public static final String MARKDOWN_SUFFIX = ".md";

    // --- Provider shortcuts: the fixed path of each, its target relative to the link's directory, and the
    // source a release must deliver to get it: a file, or a folder ending with a slash ---
    public static final Map<ProviderShortcutName, String> PROVIDER_SHORTCUT_PATHS = Map.of(
            ProviderShortcutName.ROOT_AGENTS_FILE, AGENTS_FILE,
            ProviderShortcutName.CLAUDE_RULES, ClaudeCodePathConstant.CLAUDE_RULES_LINK
    );
    public static final Map<ProviderShortcutName, String> PROVIDER_SHORTCUT_TARGETS = Map.of(
            ProviderShortcutName.ROOT_AGENTS_FILE, AGENTS_DIRECTORY_FILE,
            ProviderShortcutName.CLAUDE_RULES, ClaudeCodePathConstant.CLAUDE_RULES_TARGET
    );
    public static final Map<ProviderShortcutName, String> PROVIDER_SHORTCUT_SOURCES = Map.of(
            ProviderShortcutName.ROOT_AGENTS_FILE, AGENTS_DIRECTORY_FILE,
            ProviderShortcutName.CLAUDE_RULES, RULES_FOLDER
    );

    // --- Generated provider files: the fixed path of each file Skills generates in a provider's own format, and the
    // source it is generated from ---
    public static final Map<ProviderGeneratedFileName, String> PROVIDER_GENERATED_FILE_PATHS = Map.of(
            ProviderGeneratedFileName.CODEX_HOOKS, CodexPathConstant.HOOKS_FILE,
            ProviderGeneratedFileName.CODEX_RULES, CodexPathConstant.RULES_FILE
    );
    public static final Map<ProviderGeneratedFileName, String> PROVIDER_GENERATED_FILE_SOURCES = Map.of(
            ProviderGeneratedFileName.CODEX_HOOKS, GUARDRAILS_FOLDER,
            ProviderGeneratedFileName.CODEX_RULES, GUARDRAILS_FOLDER
    );
    // Every generated file ends its lines with a line feed whatever the server's platform, so its bytes,
    // and the hash the release signs, are the same on every machine that composes the release.
    public static final String GENERATED_LINE_BREAK = "\n";
    public static final String GENERATED_JSON_INDENT = "  ";
    // An empty object or array is written {} or [], without the space Jackson puts between the brackets.
    public static final String GENERATED_JSON_EMPTY_SEPARATOR = "";

    // --- Skill folder mapping ---
    public static final String SKILL_WORKFLOWS_FOLDER = "workflows/";
    public static final String SKILL_SCRIPTS_FOLDER = "scripts/";
    public static final String SKILL_RULES_FOLDER = "rules/";
    public static final String SKILL_CONVENTIONS_FOLDER = "conventions/";
    public static final Set<String> TOOL_PARAMETER_JSON_SUFFIXES = Set.of(".json");
    public static final Set<String> TOOL_PARAMETER_YAML_SUFFIXES = Set.of(".yaml", ".yml");
    public static final String MEDIA_TYPE_FALLBACK = "application/octet-stream";
    public static final String MEDIA_TYPE_MARKDOWN = "text/markdown";

    // --- Path mapping: placeholders and notes of the rows ---
    public static final String PATTERN_PATH = "<path>";
    public static final String PATTERN_NAME = "<name>";
    public static final String PATTERN_ROOT_PATH = "<rootPath>";
    public static final String PATTERN_PACK = "<pack>";
    public static final String MOUNT_NAME_SEPARATOR = "-";
    public static final String PATTERN_SKILL_CONVENTION_FOLDERS = "{rules,conventions}/";
    public static final String PATTERN_TOOL_PARAMETER_SUFFIXES = ".{json,yaml,yml}";
    public static final String NOTE_MOUNT_AGENTS_FILE = "AGENTS.md of a pack mounted in a folder, stored as AGENTS.md";
    public static final String NOTE_SKILL_SCRIPT = "also any file of the skill with the executable bit";
    public static final String NOTE_SKILL_TOOL_PARAMETER = "outside workflows/, scripts/, rules/ and conventions/";
    public static final String NOTE_SKILL_REFERENCE = "every other file of the skill directory";
    public static final String NOTE_SKILL_LINK = "a link to ../../.agents/skills/<name>, rendered from the skill and never stored";
    public static final String NOTE_GUARDRAIL = "always-on; the Agents app spells it into .claude/settings.json and the Codex files";
    public static final String NOTE_PROVIDER_SHORTCUT = "a link to %s that the Agents app adds to every release that delivers it; never stored";
    public static final String NOTE_PROVIDER_GENERATED_FILE = "generated by the Agents app from %s in every release; never stored";

    // --- Provider notes: shared by several providers; the texts of one provider are in its own constant class ---
    public static final String PROVIDER_NOTE_GUARDRAIL_NAMED = "only when AGENTS.md names it; only Claude Code and Codex enforce it";
    public static final String PROVIDER_NOTE_SKILL = "the description loads at start, the body when the provider picks the skill";
    public static final String PROVIDER_NOTE_NAMED_BY_AGENTS_FILE = "read when AGENTS.md names it";
    public static final String PROVIDER_NOTE_MOUNT_AGENTS_FILE = "AGENTS.md of a pack mounted in a folder; read when the provider works on files below <rootPath>";

    // --- Provider comparison: the provider-neutral source of each row, and the notes shared by every provider ---
    public static final String COMPARE_SOURCE_SKILL = SKILLS_FOLDER + PATTERN_NAME + PATH_SEPARATOR;
    public static final String COMPARE_SOURCE_GUARDRAIL_PERMISSION = GUARDRAILS_FOLDER + PATTERN_NAME + MARKDOWN_SUFFIX + " PERMISSION";
    public static final String COMPARE_SOURCE_GUARDRAIL_HOOK = GUARDRAILS_FOLDER + PATTERN_NAME + MARKDOWN_SUFFIX + " HOOK";
    public static final String COMPARE_SOURCE_HOOK_SCRIPTS = HOOKS_FOLDER + " scripts the HOOK guardrails run";
    public static final String COMPARE_SOURCE_SKILL_ALLOWED_TOOLS = COMPARE_SOURCE_SKILL + SKILL_FILE + " allowed-tools";
    public static final String COMPARE_SOURCE_SKILL_ARGUMENT_HINT = COMPARE_SOURCE_SKILL + SKILL_FILE + " argument-hint";
    public static final String COMPARE_SOURCE_SKILL_HOOKS = COMPARE_SOURCE_SKILL + SKILL_FILE + " hooks";
    public static final String COMPARE_SKILL_OPENAI_FILE = "agents/openai.yaml";
    public static final String COMPARE_SOURCE_SKILL_OPENAI = COMPARE_SOURCE_SKILL + COMPARE_SKILL_OPENAI_FILE;
    public static final String COMPARE_SOURCE_SUBAGENT = SUBAGENTS_FOLDER + PATTERN_NAME + MARKDOWN_SUFFIX;
    public static final String COMPARE_SOURCE_SETTINGS_OTHER = SETTINGS_FILE + " other keys";
    public static final String COMPARE_SOURCE_REFERENCED = ROLES_FOLDER + " " + WORKFLOWS_FOLDER + " " + TEMPLATES_FOLDER;
    public static final String COMPARE_NOTE_NOT_CHECKED = "not checked for this provider";
    public static final String COMPARE_NOTE_REFERENCED = "read when a skill points to it";

    // --- Path mapping request ---
    public static final int PATH_MAPPING_VERSION_IDS_MAX = 20;
    public static final String PATH_MAPPING_VERSION_IDS_SIZE_MESSAGE = "must name at most 20 version ids";

    // --- Frontmatter keys ---
    public static final String FRONTMATTER_NAME = "name";
    public static final String FRONTMATTER_TITLE = "title";
    public static final String FRONTMATTER_DESCRIPTION = "description";
    public static final String FRONTMATTER_PATHS = "paths";
    public static final String FRONTMATTER_OVERRIDES = "overrides";
    public static final String FRONTMATTER_MODEL = "model";
    public static final String FRONTMATTER_MAX_TURNS = "maxTurns";
    public static final String FRONTMATTER_TOOLS = "tools";
    public static final String FRONTMATTER_WHEN_TO_USE = "when_to_use";
    public static final String FRONTMATTER_CATEGORY = "category";
    public static final String FRONTMATTER_TYPE = "type";
    public static final String FRONTMATTER_GUARD_TYPE = "guardType";
    public static final String FRONTMATTER_DECISION = "decision";
    public static final String FRONTMATTER_PATTERNS = "patterns";
    public static final String FRONTMATTER_EVENT = "event";
    public static final String FRONTMATTER_MATCHER = "matcher";
    public static final String FRONTMATTER_SCRIPT = "script";
    // The only keys each guardrail type may hold, in the order a refusal names them: paths and
    // overrides would make it a scoped or narrowing rule, and a key of the other type would be ignored
    // while the author believes it applies.
    public static final List<String> GUARDRAIL_PERMISSION_KEYS = List.of(FRONTMATTER_TYPE, FRONTMATTER_CATEGORY,
            FRONTMATTER_DESCRIPTION, FRONTMATTER_GUARD_TYPE, FRONTMATTER_DECISION, FRONTMATTER_PATTERNS);
    public static final List<String> GUARDRAIL_HOOK_KEYS = List.of(FRONTMATTER_TYPE, FRONTMATTER_CATEGORY,
            FRONTMATTER_DESCRIPTION, FRONTMATTER_EVENT, FRONTMATTER_MATCHER, FRONTMATTER_SCRIPT);
    public static final String GUARDRAIL_KEYS_SEPARATOR = ", ";

    public static final String MARKDOWN_HEADING_PREFIX = "# ";

    // --- Frontmatter reader messages ---
    public static final String FRONTMATTER_NOT_CLOSED_MESSAGE = "the frontmatter block is not closed by a line of ---";
    public static final String FRONTMATTER_NOT_MAPPING_MESSAGE = "the frontmatter is not a mapping of keys";
    public static final String FRONTMATTER_UNCLEAR_LINE_BREAK_MESSAGE =
            "the frontmatter holds a line break other than LF or CRLF, or a byte order mark after the start of the file";
    public static final String FRONTMATTER_UNCLEAR_DELIMITER_MESSAGE =
            "a --- line holds whitespace around it, so readers disagree on where the frontmatter ends";

    // --- Refusal reasons of INVALID_FILE and NOT_DELIVERABLE ---
    public static final String NOT_DELIVERABLE_REASON = "no file kind is delivered at this path";
    public static final String SYMLINK_NOT_STORED_REASON = "only the link .claude/skills/<name> to its skill directory is kept as "
            + "a symlink";
    public static final String PROVIDER_SHORTCUT_DERIVED_REASON = "The Agents app adds the link %s to every release that delivers %s; a pack does "
            + "not store it";
    public static final String PROVIDER_GENERATED_FILE_GENERATED_REASON = "The Agents app generates %s from %s in every release; a pack does not store it";
    public static final String SKILL_LINK_TARGET_REASON = "the link of a skill must point at ../../.agents/skills/%s";
    public static final String SKILL_LINK_DELETE_REASON = "the link of a skill follows its SKILL.md; delete the SKILL.md instead";
    public static final String NOT_UTF8_REASON = "the file is not valid UTF-8 text";
    public static final String FRONTMATTER_INVALID_REASON = "the frontmatter cannot be read: %s";
    public static final String FIELD_NOT_TEXT_REASON = "the frontmatter field %s must be a text value";
    public static final String FIELD_NOT_TEXT_LIST_REASON = "the frontmatter field %s must be a text value or a list of text values";
    public static final String FIELD_NOT_INTEGER_REASON = "the frontmatter field %s must be a whole number";
    public static final String FIELD_REQUIRED_REASON = "the frontmatter field %s is required";
    public static final String FIELD_TOO_LONG_REASON = "the frontmatter field %s is longer than %d characters";
    public static final String MAX_TURNS_REASON = "maxTurns must be 1 or more";
    public static final String SUBAGENT_NAME_TAKEN_REASON = "the subagent name %s is already used by %s";
    public static final String SETTINGS_NOT_OBJECT_REASON = "the settings file is not a JSON object";
    public static final String TOOL_PARAMETER_INVALID_REASON = "the %s file cannot be read: %s";
    public static final String SKILL_WITHOUT_SKILL_FILE_REASON = "the skill directory %s has no SKILL.md";
    public static final String PATH_TWICE_REASON = "the path is given twice";
    public static final String PATH_TOO_LONG_REASON = "the path inside the skill is longer than %d characters";
    public static final String VALIDATION_FAILED_REASON = "the file breaks a delivery rule";
    public static final String GUARDRAIL_NAME_REASON = "a guardrail is .agents/rules/guardrails/<name>.md with a name of 1 to 60 "
            + "lower case letters, digits and hyphens that starts with a letter or digit";
    public static final String GUARDRAIL_KEY_UNKNOWN_REASON = "the frontmatter key %s is not allowed in a %s guardrail; it takes %s";
    public static final String GUARDRAIL_VALUE_UNKNOWN_REASON = "the %s %s is not one of %s";
    public static final String GUARDRAIL_BODY_EMPTY_REASON = "the guardrail has no instruction text after its frontmatter";
    public static final String GUARDRAIL_BODY_TOO_LONG_REASON = "the instruction text has %d characters; a guardrail holds at most %d";
    public static final String GUARDRAIL_PATTERNS_MISSING_REASON = "a PERMISSION guardrail names 1 to %d patterns";
    public static final String GUARDRAIL_PATTERNS_TOO_MANY_REASON = "the guardrail has %d patterns; it holds at most %d";
    public static final String GUARDRAIL_PATTERN_TOO_LONG_REASON = "a pattern is longer than %d characters";
    public static final String GUARDRAIL_PATTERN_DUPLICATE_REASON = "the pattern %s appears twice";
    public static final String GUARDRAIL_PATTERN_PROVIDER_SPELLING_REASON = "the pattern %s is a provider's spelling; write the plain "
            + "value, such as git push * for Bash(git push *), and the Agents app spells it per provider";
    public static final String GUARDRAIL_PATTERN_INVALID_REASON = "the %s pattern %s is refused: %s";
    // The value rule of each guard type, completing GUARDRAIL_PATTERN_INVALID_REASON.
    public static final String GUARDRAIL_COMMAND_RULE = "a command has no surrounding whitespace or control character, "
            + "and :* stands only at the end, * anywhere";
    public static final String GUARDRAIL_FILE_RULE = "a path such as **/.env has no surrounding whitespace or control "
            + "character and names no URL or domain; use guard type DOMAIN for a host";
    public static final String GUARDRAIL_DOMAIN_RULE = "a domain is an exact lower-case host such as evil.io: no scheme, path, "
            + "port, wildcard or upper case, at most %d characters";
    public static final String GUARDRAIL_MATCHER_REASON = "the matcher %s may hold only letters, digits, _, | and *, so Claude "
            + "Code and Codex read it alike";
    public static final String GUARDRAIL_SCRIPT_REASON = "the script %s must be a path below .agents/hooks/ without .., "
            + "ending in .sh or .py";
    public static final String SETTINGS_GENERATED_KEY_REASON = "%s comes from the guardrails; write a PERMISSION or HOOK "
            + "guardrail instead";
    public static final String REMOVAL_IN_TREE_REASON = "a whole file tree holds files only; a removal is a single-file change";

    // --- Column limits of the kind tables ---
    public static final int RELATIVE_PATH_MAX = 500;
    public static final int SKILL_PART_PATH_MAX = 300;
    public static final int PART_NAME_MAX = 300;
    public static final int TITLE_MAX = 300;
    public static final int DESCRIPTION_MAX = 4000;
    public static final int NAME_MAX = 100;
    public static final int MODEL_MAX = 100;
}
