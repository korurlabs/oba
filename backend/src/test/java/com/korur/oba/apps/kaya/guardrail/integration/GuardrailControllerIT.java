package com.korur.oba.apps.kaya.guardrail.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 2. Third-party

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.render.dto.embedded.SourceFile;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.support.AbstractVersionIT;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The guardrail reads: the list of a version sorted by name with each guardrail's category, type fields and
 * the providers that run a HOOK, and the detail with the file's text and no providers.
 */
class GuardrailControllerIT extends AbstractVersionIT {

    private static final String PROTECT_SECRETS = "---\ntype: PERMISSION\ncategory: SECURITY\n"
            + "description: Keep secrets out of sessions\nguardType: COMMAND\ndecision: DENY\n"
            + "patterns:\n  - kagi secrets delete\n---\nNever delete secrets.\n";
    private static final String BASH_ATTRIBUTION = "---\ntype: HOOK\ncategory: QUALITY\nevent: PRE_TOOL_USE\nmatcher: Bash\n"
            + "script: pre-bash-attribution.sh\n---\nCommits carry no AI credit.\n";
    private static final String SKILL_LOG = "---\ntype: HOOK\ncategory: QUALITY\nevent: PRE_TOOL_USE\nmatcher: Skill\n"
            + "script: skill-log.sh\n---\nEvery skill load is logged.\n";

    private UUID versionId;

    @BeforeEach
    void setUp() {
        initTenant();
        versionId = approvedVersion(insertPack(tenant.organization(), "guardrails"), 1);
        renderService.parse(tenant.organization().getId(), versionId, List.of(
                SourceFile.of(".agents/rules/guardrails/protect-secrets.md", FileMode.FILE, utf8(PROTECT_SECRETS)),
                SourceFile.of(".agents/rules/guardrails/bash-attribution.md", FileMode.FILE, utf8(BASH_ATTRIBUTION)),
                SourceFile.of(".agents/rules/guardrails/skill-log.md", FileMode.FILE, utf8(SKILL_LOG))));
    }

    @Test
    void getGuardrails_versionWithThreeGuardrails_listsThemByNameWithTheirProviders() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/kaya/guardrails?versionId=" + versionId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].name").value("bash-attribution"))
                .andExpect(jsonPath("$.data[0].type").value("HOOK"))
                .andExpect(jsonPath("$.data[0].matcher").value("Bash"))
                .andExpect(jsonPath("$.data[0].providers.length()").value(2))
                .andExpect(jsonPath("$.data[0].providers[0]").value("CLAUDE_CODE"))
                .andExpect(jsonPath("$.data[0].providers[1]").value("CODEX"))
                .andExpect(jsonPath("$.data[1].name").value("protect-secrets"))
                .andExpect(jsonPath("$.data[1].path").value("protect-secrets.md"))
                .andExpect(jsonPath("$.data[1].category").value("SECURITY"))
                .andExpect(jsonPath("$.data[1].description").value("Keep secrets out of sessions"))
                .andExpect(jsonPath("$.data[1].type").value("PERMISSION"))
                .andExpect(jsonPath("$.data[1].providers.length()").value(0))
                .andExpect(jsonPath("$.data[1].sizeBytes").value(PROTECT_SECRETS.length()))
                .andExpect(jsonPath("$.data[2].name").value("skill-log"))
                .andExpect(jsonPath("$.data[2].providers.length()").value(1))
                .andExpect(jsonPath("$.data[2].providers[0]").value("CLAUDE_CODE"));
    }

    @Test
    void getGuardrail_ownRow_returnsTheFileTextWithoutProviders() throws Exception {
        UUID id = jdbcTemplate.queryForObject("SELECT id FROM kaya.guardrails WHERE version_id = ? AND name = ?",
                UUID.class, versionId, "protect-secrets");

        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/kaya/guardrails/" + id), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id.toString()))
                .andExpect(jsonPath("$.data.content").value(PROTECT_SECRETS))
                .andExpect(jsonPath("$.data.providers").doesNotExist())
                .andExpect(jsonPath("$.data.createdAt").exists());
    }

    @Test
    void getGuardrails_noVersionId_answers422() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/kaya/guardrails"), member, null))
                .andExpect(status().isUnprocessableEntity());
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
