package com.korur.oba.apps.skills.guardrail.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.guardrail.enums.GuardrailCategory;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;

/**
 * The index of one guardrail file as the render domain extracts it on parse: the stored blob and the
 * frontmatter fields. A {@link GuardrailType#PERMISSION} fills guard type, decision and patterns, a
 * {@link GuardrailType#HOOK} fills event, matcher and script; the fields of the other type stay null or
 * empty.
 *
 * @param name          the file name below .agents/rules/guardrails/ without .md
 * @param contentBlobId the blob holding the whole file, frontmatter included
 * @param category      the frontmatter category
 * @param description   the frontmatter description, or null
 * @param type          the frontmatter type
 * @param guardType     the frontmatter guardType of a PERMISSION, a {@link PermissionGuardType}; null for a HOOK
 * @param decision      the frontmatter decision of a PERMISSION; null for a HOOK
 * @param patterns      the frontmatter patterns of a PERMISSION; empty for a HOOK
 * @param event         the frontmatter event of a HOOK; null for a PERMISSION
 * @param matcher       the frontmatter matcher of a HOOK, or null
 * @param script        the frontmatter script of a HOOK, relative to .agents/hooks/; null for a PERMISSION
 */
public record GuardrailIndex(
        String name,
        UUID contentBlobId,
        GuardrailCategory category,
        String description,
        GuardrailType type,
        PermissionGuardType guardType,
        GuardrailDecision decision,
        List<String> patterns,
        GuardrailHookEvent event,
        String matcher,
        String script
) {
}
