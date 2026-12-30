package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.guardrail.dto.response.embedded.GuardrailPatternMapping;
import com.korur.oba.apps.skills.guardrail.dto.response.embedded.GuardrailProviderSpelling;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.render.constant.CodexPathConstant;
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.dto.internal.GuardrailSourceInternal;
import com.korur.oba.apps.skills.render.enums.AgentProvider;

/**
 * The table the Guardrails page shows for one guardrail: per pattern, what Claude Code and Codex get. Each
 * cell comes from the renderer that writes the release, {@link ClaudeSettingsFile} and {@link CodexFiles},
 * so the page never shows a spelling a release does not write.
 *
 * Used by {@link com.korur.oba.apps.skills.guardrail.service.impl.GuardrailQueryServiceImpl}, for the detail's
 * rows and the list's hook providers.
 */
@Component
@RequiredArgsConstructor
public class GuardrailMappings {

    private final ClaudeSettingsFile claudeSettingsFile;
    private final CodexFiles codexFiles;

    /**
     * The rows of one guardrail.
     *
     * @param guardrail the guardrail
     * @return one {@link GuardrailPatternMapping} per pattern in written order; one row for a HOOK, whose
     *         pattern is its matcher, or * when it runs for every tool
     */
    public List<GuardrailPatternMapping> of(GuardrailSourceInternal guardrail) {
        if (guardrail.type() == GuardrailType.HOOK) {
            String pattern = guardrail.matcher();
            if (pattern == null) {
                pattern = CodexPathConstant.MATCHER_ALL;
            }
            return List.of(row(guardrail, pattern));
        }
        List<GuardrailPatternMapping> rows = new ArrayList<>();
        // One row per pattern, in the order the guardrail lists them.
        for (String pattern : guardrail.patterns()) {
            rows.add(row(guardrail, pattern));
        }
        return rows;
    }

    /**
     * The providers that run a guardrail's script, asked of the same renderer calls as {@link #of} and the
     * release, so the Rules page's Hooks tab never names a provider the release leaves out. No file is
     * rendered: a HOOK costs one matcher split, a PERMISSION nothing.
     *
     * @param guardrail the guardrail
     * @return for a HOOK, {@link AgentProvider#CLAUDE_CODE} when {@link ClaudeSettingsFile#entries} spells it
     *         and {@link AgentProvider#CODEX} when {@link CodexFiles#entries} spells it, in that order; empty for
     *         a PERMISSION, whose patterns each provider spells on its own
     */
    public List<AgentProvider> providersOf(GuardrailSourceInternal guardrail) {
        List<AgentProvider> providers = new ArrayList<>();
        if (guardrail.type() != GuardrailType.HOOK) {
            return providers;
        }
        if (!claudeSettingsFile.entries(guardrail, null).isEmpty()) {
            providers.add(AgentProvider.CLAUDE_CODE);
        }
        if (!codexFiles.entries(guardrail, null).isEmpty()) {
            providers.add(AgentProvider.CODEX);
        }
        return providers;
    }

    private GuardrailPatternMapping row(GuardrailSourceInternal guardrail, String pattern) {
        GuardrailProviderSpelling claudeCode = new GuardrailProviderSpelling(claudeSettingsFile.entries(guardrail, pattern),
                RenderConstant.SETTINGS_FILE, ClaudeSettingsFile.section(guardrail), null);
        return new GuardrailPatternMapping(pattern, claudeCode, codexSpelling(guardrail, pattern));
    }

    private GuardrailProviderSpelling codexSpelling(GuardrailSourceInternal guardrail, String pattern) {
        String reason = codexFiles.notMappedReason(guardrail, pattern);
        // A pattern Codex does not enforce has no file or section; the reason says why.
        if (reason != null) {
            return new GuardrailProviderSpelling(List.of(), null, null, reason);
        }
        return new GuardrailProviderSpelling(codexFiles.entries(guardrail, pattern), CodexFiles.file(guardrail),
                CodexFiles.section(guardrail), null);
    }
}
