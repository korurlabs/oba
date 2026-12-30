package com.korur.oba.apps.skills.guardrail.integration;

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
import com.korur.oba.apps.skills.render.dto.embedded.SourceFile;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.support.AbstractVersionIT;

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
    private static final String PROTECT_ENV = "---\ntype: PERMISSION\ncategory: SECURITY\nguardType: FILE\ndecision: ASK\n"
            + "patterns:\n  - ./.env\n  - ~/.ssh/**\n---\nAsk before touching env files.\n";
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
                SourceFile.of(".agents/rules/guardrails/protect-env.md", FileMode.FILE, utf8(PROTECT_ENV)),
                SourceFile.of(".agents/rules/guardrails/bash-attribution.md", FileMode.FILE, utf8(BASH_ATTRIBUTION)),
                SourceFile.of(".agents/rules/guardrails/skill-log.md", FileMode.FILE, utf8(SKILL_LOG))));
    }

    @Test
    void getGuardrails_versionWithFourGuardrails_listsThemByNameWithTheirProviders() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails?versionId=" + versionId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(4))
                .andExpect(jsonPath("$.data[0].name").value("bash-attribution"))
                .andExpect(jsonPath("$.data[0].type").value("HOOK"))
                .andExpect(jsonPath("$.data[0].matcher").value("Bash"))
                .andExpect(jsonPath("$.data[0].providers.length()").value(2))
                .andExpect(jsonPath("$.data[0].providers[0]").value("CLAUDE_CODE"))
                .andExpect(jsonPath("$.data[0].providers[1]").value("CODEX"))
                .andExpect(jsonPath("$.data[1].name").value("protect-env"))
                .andExpect(jsonPath("$.data[2].name").value("protect-secrets"))
                .andExpect(jsonPath("$.data[2].path").value("protect-secrets.md"))
                .andExpect(jsonPath("$.data[2].category").value("SECURITY"))
                .andExpect(jsonPath("$.data[2].description").value("Keep secrets out of sessions"))
                .andExpect(jsonPath("$.data[2].type").value("PERMISSION"))
                .andExpect(jsonPath("$.data[2].providers.length()").value(0))
                .andExpect(jsonPath("$.data[2].sizeBytes").value(PROTECT_SECRETS.length()))
                .andExpect(jsonPath("$.data[3].name").value("skill-log"))
                .andExpect(jsonPath("$.data[3].providers.length()").value(1))
                .andExpect(jsonPath("$.data[3].providers[0]").value("CLAUDE_CODE"));
    }

    @Test
    void getGuardrails_permission_listsGuardTypeDecisionAndPatternsWithoutHookFields() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails?versionId=" + versionId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[1].guardType").value("FILE"))
                .andExpect(jsonPath("$.data[1].decision").value("ASK"))
                .andExpect(jsonPath("$.data[1].patterns.length()").value(2))
                .andExpect(jsonPath("$.data[1].patterns[0]").value("./.env"))
                .andExpect(jsonPath("$.data[1].patterns[1]").value("~/.ssh/**"))
                .andExpect(jsonPath("$.data[1].event").doesNotExist())
                .andExpect(jsonPath("$.data[1].matcher").doesNotExist())
                .andExpect(jsonPath("$.data[1].script").doesNotExist())
                .andExpect(jsonPath("$.data[2].guardType").value("COMMAND"))
                .andExpect(jsonPath("$.data[2].decision").value("DENY"))
                .andExpect(jsonPath("$.data[2].patterns[0]").value("kagi secrets delete"));
    }

    @Test
    void getGuardrails_hook_listsEventMatcherAndScriptWithoutPermissionFields() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails?versionId=" + versionId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].event").value("PRE_TOOL_USE"))
                .andExpect(jsonPath("$.data[0].matcher").value("Bash"))
                .andExpect(jsonPath("$.data[0].script").value("pre-bash-attribution.sh"))
                .andExpect(jsonPath("$.data[0].guardType").doesNotExist())
                .andExpect(jsonPath("$.data[0].decision").doesNotExist())
                .andExpect(jsonPath("$.data[0].patterns.length()").value(0));
    }

    @Test
    void getGuardrail_ownRow_returnsTheFileTextWithoutProviders() throws Exception {
        UUID id = jdbcTemplate.queryForObject("SELECT id FROM skills.guardrails WHERE version_id = ? AND name = ?",
                UUID.class, versionId, "protect-secrets");

        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails/" + id), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id.toString()))
                .andExpect(jsonPath("$.data.content").value(PROTECT_SECRETS))
                .andExpect(jsonPath("$.data.providers").doesNotExist())
                .andExpect(jsonPath("$.data.createdAt").exists());
    }

    @Test
    void getGuardrail_filePermission_returnsTypeFieldsAndOneMappingRowPerPattern() throws Exception {
        UUID id = idOf("protect-env");

        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails/" + id), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("PERMISSION"))
                .andExpect(jsonPath("$.data.guardType").value("FILE"))
                .andExpect(jsonPath("$.data.decision").value("ASK"))
                .andExpect(jsonPath("$.data.patterns[1]").value("~/.ssh/**"))
                .andExpect(jsonPath("$.data.mappings.length()").value(2))
                .andExpect(jsonPath("$.data.mappings[0].pattern").value("./.env"))
                .andExpect(jsonPath("$.data.mappings[0].claudeCode.entries[0]").value("Read(./.env)"))
                .andExpect(jsonPath("$.data.mappings[0].claudeCode.entries[1]").value("Edit(./.env)"))
                .andExpect(jsonPath("$.data.mappings[0].claudeCode.file").value(".claude/settings.json"))
                .andExpect(jsonPath("$.data.mappings[0].claudeCode.section").value("permissions.ask"))
                .andExpect(jsonPath("$.data.mappings[0].codex.entries.length()").value(0))
                .andExpect(jsonPath("$.data.mappings[0].codex.reason").value("Codex limits files by sandbox profile in config.toml"))
                .andExpect(jsonPath("$.data.mappings[1].pattern").value("~/.ssh/**"))
                .andExpect(jsonPath("$.data.event").doesNotExist())
                .andExpect(jsonPath("$.data.script").doesNotExist());
    }

    @Test
    void getGuardrail_commandPermission_mapsToACodexRulesEntry() throws Exception {
        UUID id = idOf("protect-secrets");

        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails/" + id), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.guardType").value("COMMAND"))
                .andExpect(jsonPath("$.data.mappings.length()").value(1))
                .andExpect(jsonPath("$.data.mappings[0].claudeCode.entries[0]").value("Bash(kagi secrets delete)"))
                .andExpect(jsonPath("$.data.mappings[0].codex.file").value(".codex/rules/permissions.rules"))
                .andExpect(jsonPath("$.data.mappings[0].codex.entries.length()").value(1))
                .andExpect(jsonPath("$.data.mappings[0].codex.reason").doesNotExist());
    }

    @Test
    void getGuardrail_hook_returnsEventMatcherScriptAndOneMappingRow() throws Exception {
        UUID id = idOf("bash-attribution");

        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails/" + id), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("HOOK"))
                .andExpect(jsonPath("$.data.event").value("PRE_TOOL_USE"))
                .andExpect(jsonPath("$.data.matcher").value("Bash"))
                .andExpect(jsonPath("$.data.script").value("pre-bash-attribution.sh"))
                .andExpect(jsonPath("$.data.guardType").doesNotExist())
                .andExpect(jsonPath("$.data.decision").doesNotExist())
                .andExpect(jsonPath("$.data.patterns.length()").value(0))
                .andExpect(jsonPath("$.data.mappings.length()").value(1))
                .andExpect(jsonPath("$.data.mappings[0].pattern").value("Bash"))
                .andExpect(jsonPath("$.data.mappings[0].claudeCode.section").value("hooks.PreToolUse"))
                .andExpect(jsonPath("$.data.mappings[0].codex.file").value(".codex/hooks.json"))
                .andExpect(jsonPath("$.data.mappings[0].codex.section").value("hooks.PreToolUse"));
    }

    @Test
    void getGuardrail_hookForToolsCodexLacks_mapsToClaudeCodeOnlyWithAReason() throws Exception {
        UUID id = idOf("skill-log");

        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails/" + id), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mappings[0].claudeCode.entries.length()").value(1))
                .andExpect(jsonPath("$.data.mappings[0].codex.entries.length()").value(0))
                .andExpect(jsonPath("$.data.mappings[0].codex.reason").exists());
    }

    @Test
    void getGuardrail_listRowsOfTheList_haveNoMappings() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails?versionId=" + versionId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].mappings").doesNotExist());
    }

    private UUID idOf(String name) {
        return jdbcTemplate.queryForObject("SELECT id FROM skills.guardrails WHERE version_id = ? AND name = ?",
                UUID.class, versionId, name);
    }

    @Test
    void getGuardrails_noVersionId_answers422() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/skills/guardrails"), member, null))
                .andExpect(status().isUnprocessableEntity());
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
