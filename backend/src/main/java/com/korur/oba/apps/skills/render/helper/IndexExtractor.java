package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

// 4. Internal
import com.korur.oba.apps.skills.agentsfile.dto.embedded.AgentsFileIndex;
import com.korur.oba.apps.skills.convention.dto.embedded.ConventionIndex;
import com.korur.oba.apps.skills.guardrail.constant.GuardrailConstant;
import com.korur.oba.apps.skills.guardrail.dto.embedded.GuardrailIndex;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailCategory;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.skills.hook.dto.embedded.HookIndex;
import com.korur.oba.apps.skills.reference.dto.embedded.ReferenceIndex;
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.dto.embedded.SkillPartFile;
import com.korur.oba.apps.skills.render.dto.embedded.SourceFile;
import com.korur.oba.apps.skills.render.dto.internal.DeliveryPathInternal;
import com.korur.oba.apps.skills.render.dto.internal.FrontmatterInternal;
import com.korur.oba.apps.skills.render.dto.internal.LinkCandidateInternal;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.role.dto.embedded.RoleIndex;
import com.korur.oba.apps.skills.rule.dto.embedded.RuleIndex;
import com.korur.oba.apps.skills.script.dto.embedded.ScriptIndex;
import com.korur.oba.apps.skills.subagent.dto.embedded.SubagentIndex;
import com.korur.oba.apps.skills.template.dto.embedded.TemplateIndex;
import com.korur.oba.apps.skills.toolparameter.dto.embedded.ToolParameterIndex;
import com.korur.oba.apps.skills.validation.constant.ValidationConstant;
import com.korur.oba.apps.skills.validation.helper.PermissionRules;
import com.korur.oba.apps.skills.workflow.dto.embedded.WorkflowIndex;

/**
 * Extracts the index of each kind from one file. Each method reads the file completely and refuses
 * it before anything is stored, and returns a function that builds the index once the blob id is
 * known, so a parse checks every file first and writes afterwards.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class IndexExtractor {

    private IndexExtractor() {
    }

    /** The index of an AGENTS.md, which has no typed column besides its placement. */
    public static Function<UUID, AgentsFileIndex> agentsFile(DeliveryPathInternal delivery) {
        return blobId -> new AgentsFileIndex(delivery.placement(), blobId);
    }

    /**
     * The index of a rule: its description, its paths and the convention docs its body links to, so
     * the rule's convention relation always matches its Markdown.
     */
    public static Function<UUID, RuleIndex> rule(DeliveryPathInternal delivery, SourceFile file) {
        String path = delivery.path();
        String text = IndexFields.text(path, file.content());
        FrontmatterInternal frontmatter = IndexFields.frontmatter(path, text);
        String description = IndexFields.optionalText(path, frontmatter, RenderConstant.FRONTMATTER_DESCRIPTION,
                RenderConstant.DESCRIPTION_MAX);
        List<String> paths = IndexFields.textList(path, frontmatter, RenderConstant.FRONTMATTER_PATHS);
        List<String> conventionPaths = conventionPaths(path, text);
        return blobId -> new RuleIndex(delivery.relativePath(), blobId, description, paths == null ? List.of() : paths,
                file.overridesPath(), conventionPaths);
    }

    /**
     * The index of a guardrail. The file name must match {@link GuardrailConstant#NAME_PATTERN}; the
     * frontmatter names a {@link GuardrailType} and holds only the keys of that type
     * ({@link RenderConstant#GUARDRAIL_PERMISSION_KEYS} or {@link RenderConstant#GUARDRAIL_HOOK_KEYS}), so
     * a key the type ignores is never believed to apply; the category is one of
     * {@link GuardrailCategory}; and the instruction text after the frontmatter holds 1 to 4000
     * characters, not counting surrounding whitespace, since it loads in every session.
     *
     * A PERMISSION guardrail names a {@link PermissionGuardType}, a {@link GuardrailDecision} and 1 to
     * 20 provider-neutral patterns, each held by {@link PermissionRules} to the value rule of its guard type
     * and none twice, because Skills spells each pattern per provider in every release. A HOOK guardrail names a {@link GuardrailHookEvent}, an optional matcher
     * of {@link GuardrailConstant#MATCHER_PATTERN} and a script below .agents/hooks/ of
     * {@link GuardrailConstant#SCRIPT_PATTERN}.
     */
    public static Function<UUID, GuardrailIndex> guardrail(DeliveryPathInternal delivery, SourceFile file) {
        String path = delivery.path();
        String name = guardrailName(delivery);
        if (!name.matches(GuardrailConstant.NAME_PATTERN)) {
            throw RenderRefusals.invalidFile(path, RenderConstant.GUARDRAIL_NAME_REASON);
        }
        String text = IndexFields.text(path, file.content());
        FrontmatterInternal frontmatter = IndexFields.frontmatter(path, text);
        GuardrailType type = guardrailValue(path, RenderConstant.FRONTMATTER_TYPE, GuardrailType.class,
                IndexFields.requiredText(path, frontmatter, RenderConstant.FRONTMATTER_TYPE, RenderConstant.NAME_MAX));
        requireGuardrailKeys(path, frontmatter, type);
        GuardrailCategory category = guardrailValue(path, RenderConstant.FRONTMATTER_CATEGORY, GuardrailCategory.class,
                IndexFields.requiredText(path, frontmatter, RenderConstant.FRONTMATTER_CATEGORY, RenderConstant.NAME_MAX));
        String description = IndexFields.optionalText(path, frontmatter, RenderConstant.FRONTMATTER_DESCRIPTION,
                RenderConstant.DESCRIPTION_MAX);
        Function<UUID, GuardrailIndex> index;
        if (type == GuardrailType.HOOK) {
            index = hookGuardrail(path, frontmatter, name, category, description);
        } else {
            index = permissionGuardrail(path, frontmatter, name, category, description);
        }
        int bodyLength = IndexFields.body(text, frontmatter).strip().length();
        if (bodyLength == 0) {
            throw RenderRefusals.invalidFile(path, RenderConstant.GUARDRAIL_BODY_EMPTY_REASON);
        }
        if (bodyLength > GuardrailConstant.BODY_MAX_CHARACTERS) {
            throw RenderRefusals.invalidFile(path, String.format(RenderConstant.GUARDRAIL_BODY_TOO_LONG_REASON, bodyLength,
                    GuardrailConstant.BODY_MAX_CHARACTERS));
        }
        return index;
    }

    /**
     * The name of a guardrail: its path below .agents/rules/guardrails/ without .md. A removal is
     * classified only, so its name may be one no stored guardrail has.
     *
     * @param delivery a {@link com.korur.oba.apps.skills.render.enums.FileKind#GUARDRAIL} path
     * @return the name
     */
    public static String guardrailName(DeliveryPathInternal delivery) {
        String relativePath = delivery.relativePath();
        return relativePath.substring(0, relativePath.length() - RenderConstant.MARKDOWN_SUFFIX.length());
    }

    // Refuses a key the type does not take, naming the keys it does take.
    private static void requireGuardrailKeys(String path, FrontmatterInternal frontmatter, GuardrailType type) {
        List<String> allowed = RenderConstant.GUARDRAIL_PERMISSION_KEYS;
        if (type == GuardrailType.HOOK) {
            allowed = RenderConstant.GUARDRAIL_HOOK_KEYS;
        }
        // Every key of the frontmatter must be one the type takes.
        for (String key : frontmatter.values().keySet()) {
            // A key of the other type, or of no guardrail at all, refuses the file.
            if (!allowed.contains(key)) {
                throw RenderRefusals.invalidFile(path, String.format(RenderConstant.GUARDRAIL_KEY_UNKNOWN_REASON, key, type.name(),
                        String.join(RenderConstant.GUARDRAIL_KEYS_SEPARATOR, allowed)));
            }
        }
    }

    private static Function<UUID, GuardrailIndex> permissionGuardrail(String path, FrontmatterInternal frontmatter, String name,
                                                                      GuardrailCategory category, String description) {
        PermissionGuardType guardType = guardrailValue(path, RenderConstant.FRONTMATTER_GUARD_TYPE, PermissionGuardType.class,
                IndexFields.requiredText(path, frontmatter, RenderConstant.FRONTMATTER_GUARD_TYPE, RenderConstant.NAME_MAX));
        GuardrailDecision decision = guardrailValue(path, RenderConstant.FRONTMATTER_DECISION, GuardrailDecision.class,
                IndexFields.requiredText(path, frontmatter, RenderConstant.FRONTMATTER_DECISION, RenderConstant.NAME_MAX));
        List<String> patterns = guardrailPatterns(path, guardType,
                IndexFields.textList(path, frontmatter, RenderConstant.FRONTMATTER_PATTERNS));
        return blobId -> new GuardrailIndex(name, blobId, category, description, GuardrailType.PERMISSION, guardType,
                decision, patterns, null, null, null);
    }

    private static Function<UUID, GuardrailIndex> hookGuardrail(String path, FrontmatterInternal frontmatter, String name,
                                                                GuardrailCategory category, String description) {
        GuardrailHookEvent event = guardrailValue(path, RenderConstant.FRONTMATTER_EVENT, GuardrailHookEvent.class,
                IndexFields.requiredText(path, frontmatter, RenderConstant.FRONTMATTER_EVENT, RenderConstant.NAME_MAX));
        String matcher = IndexFields.optionalText(path, frontmatter, RenderConstant.FRONTMATTER_MATCHER,
                GuardrailConstant.MATCHER_MAX_LENGTH);
        if (matcher != null && !matcher.matches(GuardrailConstant.MATCHER_PATTERN)) {
            throw RenderRefusals.invalidFile(path, String.format(RenderConstant.GUARDRAIL_MATCHER_REASON, matcher));
        }
        String storedMatcher = storedMatcher(matcher);
        String script = IndexFields.requiredText(path, frontmatter, RenderConstant.FRONTMATTER_SCRIPT,
                GuardrailConstant.SCRIPT_MAX_LENGTH);
        if (!script.matches(GuardrailConstant.SCRIPT_PATTERN)) {
            throw RenderRefusals.invalidFile(path, String.format(RenderConstant.GUARDRAIL_SCRIPT_REASON, script));
        }
        return blobId -> new GuardrailIndex(name, blobId, category, description, GuardrailType.HOOK, null, null, List.of(),
                event, storedMatcher, script);
    }

    // An empty matcher matches every tool, as no matcher does, so both are stored as none.
    private static String storedMatcher(String matcher) {
        if (matcher == null || matcher.isEmpty()) {
            return null;
        }
        return matcher;
    }

    private static <E extends Enum<E>> E guardrailValue(String path, String key, Class<E> enumType, String value) {
        try {
            return Enum.valueOf(enumType, value);
        } catch (IllegalArgumentException e) {
            // An unknown value is the file's fault: it is refused with the values it may name.
            throw RenderRefusals.invalidFile(path, String.format(RenderConstant.GUARDRAIL_VALUE_UNKNOWN_REASON, key, value,
                    Arrays.toString(enumType.getEnumConstants())));
        }
    }

    private static List<String> guardrailPatterns(String path, PermissionGuardType guardType, List<String> patterns) {
        if (patterns == null || patterns.isEmpty()) {
            throw RenderRefusals.invalidFile(path, String.format(RenderConstant.GUARDRAIL_PATTERNS_MISSING_REASON,
                    GuardrailConstant.PATTERNS_MAX));
        }
        if (patterns.size() > GuardrailConstant.PATTERNS_MAX) {
            throw RenderRefusals.invalidFile(path, String.format(RenderConstant.GUARDRAIL_PATTERNS_TOO_MANY_REASON,
                    patterns.size(), GuardrailConstant.PATTERNS_MAX));
        }
        // Each pattern must fit the column before its value is read.
        for (String pattern : patterns) {
            // A longer pattern is refused with the limit.
            if (pattern != null && pattern.length() > GuardrailConstant.PATTERN_MAX_LENGTH) {
                throw RenderRefusals.invalidFile(path, String.format(RenderConstant.GUARDRAIL_PATTERN_TOO_LONG_REASON,
                        GuardrailConstant.PATTERN_MAX_LENGTH));
            }
        }
        List<Map<String, Object>> problems = PermissionRules.findProblems(guardType, patterns);
        if (!problems.isEmpty()) {
            Map<String, Object> first = problems.getFirst();
            throw RenderRefusals.invalidFile(path, patternReason(guardType, first.get(ValidationConstant.FIELD_RULE),
                    first.get(ValidationConstant.FIELD_PROBLEM)));
        }
        return List.copyOf(patterns);
    }

    // The refusal reason of a pattern, naming the rule it broke so the author can correct it.
    private static String patternReason(PermissionGuardType guardType, Object pattern, Object problem) {
        if (ValidationConstant.RULE_PROBLEM_DUPLICATE.equals(problem)) {
            return String.format(RenderConstant.GUARDRAIL_PATTERN_DUPLICATE_REASON, pattern);
        }
        if (ValidationConstant.RULE_PROBLEM_PROVIDER_SPELLING.equals(problem)) {
            return String.format(RenderConstant.GUARDRAIL_PATTERN_PROVIDER_SPELLING_REASON, pattern);
        }
        return String.format(RenderConstant.GUARDRAIL_PATTERN_INVALID_REASON, guardType.name(), pattern, guardTypeRule(guardType));
    }

    // The value rule of a guard type, as a refusal states it.
    private static String guardTypeRule(PermissionGuardType guardType) {
        if (guardType == PermissionGuardType.COMMAND) {
            return RenderConstant.GUARDRAIL_COMMAND_RULE;
        }
        if (guardType == PermissionGuardType.FILE) {
            return RenderConstant.GUARDRAIL_FILE_RULE;
        }
        return String.format(RenderConstant.GUARDRAIL_DOMAIN_RULE, GuardrailConstant.DOMAIN_MAX_LENGTH);
    }

    /**
     * The convention docs a Markdown text links to, each once.
     *
     * @param path the delivered path of the text, which relative links resolve against
     * @param text the text
     * @return the repository-relative paths below docs/private/conventions/, in order of appearance
     */
    public static List<String> conventionPaths(String path, String text) {
        return LinkExtractor.extract(path, text).stream()
                .map(LinkCandidateInternal::targetPath)
                .filter(target -> target.startsWith(RenderConstant.CONVENTIONS_FOLDER))
                .filter(target -> target.length() <= RenderConstant.RELATIVE_PATH_MAX)
                .distinct()
                .toList();
    }

    /** The index of a delivered convention doc. */
    public static Function<UUID, ConventionIndex> convention(DeliveryPathInternal delivery, SourceFile file) {
        String title = title(delivery.path(), file.content());
        return blobId -> new ConventionIndex(delivery.relativePath(), blobId, title, file.overridesPath());
    }

    /** The index of a role. */
    public static Function<UUID, RoleIndex> role(DeliveryPathInternal delivery, SourceFile file) {
        String title = title(delivery.path(), file.content());
        return blobId -> new RoleIndex(delivery.relativePath(), blobId, title);
    }

    /** The index of a delivered workflow. */
    public static Function<UUID, WorkflowIndex> workflow(DeliveryPathInternal delivery, SourceFile file) {
        String title = title(delivery.path(), file.content());
        return blobId -> new WorkflowIndex(delivery.relativePath(), blobId, title);
    }

    /** The index of a template. */
    public static Function<UUID, TemplateIndex> template(DeliveryPathInternal delivery, SourceFile file) {
        String title = title(delivery.path(), file.content());
        return blobId -> new TemplateIndex(delivery.relativePath(), blobId, title);
    }

    /** The index of a hook script; only the executable bit is indexed. */
    public static Function<UUID, HookIndex> hook(DeliveryPathInternal delivery, SourceFile file) {
        boolean executable = file.mode() == FileMode.EXECUTABLE;
        return blobId -> new HookIndex(delivery.relativePath(), blobId, executable);
    }

    /**
     * The index of a subagent. The name is required and maxTurns must be 1 or more, as the table
     * requires; the uniqueness of the name across the version is the caller's check.
     */
    public static Function<UUID, SubagentIndex> subagent(DeliveryPathInternal delivery, SourceFile file) {
        String path = delivery.path();
        FrontmatterInternal frontmatter = IndexFields.frontmatter(path, IndexFields.text(path, file.content()));
        String name = IndexFields.requiredText(path, frontmatter, RenderConstant.FRONTMATTER_NAME, RenderConstant.NAME_MAX);
        String description = IndexFields.optionalText(path, frontmatter, RenderConstant.FRONTMATTER_DESCRIPTION,
                RenderConstant.DESCRIPTION_MAX);
        String model = IndexFields.optionalText(path, frontmatter, RenderConstant.FRONTMATTER_MODEL, RenderConstant.MODEL_MAX);
        Integer maxTurns = IndexFields.optionalInteger(path, frontmatter, RenderConstant.FRONTMATTER_MAX_TURNS);
        if (maxTurns != null && maxTurns < 1) {
            throw RenderRefusals.invalidFile(path, RenderConstant.MAX_TURNS_REASON);
        }
        List<String> tools = IndexFields.toolList(path, frontmatter, RenderConstant.FRONTMATTER_TOOLS);
        return blobId -> new SubagentIndex(delivery.relativePath(), blobId, name, description, model, maxTurns, tools);
    }

    /** The index of a workflow part, which no folder delivers. */
    public static WorkflowIndex workflowPart(SkillPartFile part, UUID blobId) {
        return new WorkflowIndex(null, blobId, part.title());
    }

    /** The index of a convention part, which no folder delivers. */
    public static ConventionIndex conventionPart(SkillPartFile part, UUID blobId) {
        return new ConventionIndex(null, blobId, part.title(), null);
    }

    /** The index of a script part. */
    public static ScriptIndex scriptPart(SkillPartFile part, UUID blobId) {
        return new ScriptIndex(part.name(), blobId, part.executable());
    }

    /** The index of a reference part. */
    public static ReferenceIndex referencePart(SkillPartFile part, UUID blobId) {
        return new ReferenceIndex(part.name(), blobId, part.mediaType());
    }

    /** The index of a tool parameter part. */
    public static ToolParameterIndex toolParameterPart(SkillPartFile part, UUID blobId) {
        return new ToolParameterIndex(part.name(), blobId, part.format());
    }

    private static String title(String path, byte[] content) {
        String text = IndexFields.text(path, content);
        return IndexFields.title(path, IndexFields.frontmatter(path, text), text);
    }
}
