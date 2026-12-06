package com.korur.oba.apps.kaya.render.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.guardrail.dto.response.embedded.GuardrailPatternMapping;
import com.korur.oba.apps.kaya.guardrail.dto.response.embedded.GuardrailProviderSpelling;
import com.korur.oba.apps.kaya.guardrail.enums.GuardrailType;
import com.korur.oba.apps.kaya.render.constant.CodexPathConstant;
import com.korur.oba.apps.kaya.render.constant.RenderConstant;

/**
 * The table the Guardrails page shows for one guardrail: per pattern, what Claude Code and Codex get. Each
 * cell comes from the renderer that writes the release, {@link ClaudeSettingsFile} and {@link CodexFiles},
 * so the page never shows a spelling a release does not write.
 *
 * Used by {@link com.korur.oba.apps.kaya.guardrail.service.impl.GuardrailQueryServiceImpl}.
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
    public List<GuardrailPatternMapping> of(GuardrailSource guardrail) {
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

    private GuardrailPatternMapping row(GuardrailSource guardrail, String pattern) {
        GuardrailProviderSpelling claudeCode = new GuardrailProviderSpelling(claudeSettingsFile.entries(guardrail, pattern),
                RenderConstant.SETTINGS_FILE, ClaudeSettingsFile.section(guardrail), null);
        return new GuardrailPatternMapping(pattern, claudeCode, codexSpelling(guardrail, pattern));
    }

    private GuardrailProviderSpelling codexSpelling(GuardrailSource guardrail, String pattern) {
        String reason = codexFiles.notMappedReason(guardrail, pattern);
        // A pattern Codex does not enforce has no file or section; the reason says why.
        if (reason != null) {
            return new GuardrailProviderSpelling(List.of(), null, null, reason);
        }
        return new GuardrailProviderSpelling(codexFiles.entries(guardrail, pattern), CodexFiles.file(guardrail),
                CodexFiles.section(guardrail), null);
    }
}
