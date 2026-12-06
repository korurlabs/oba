package com.korur.oba.apps.kaya.render.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.render.dto.embedded.SourceFile;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.render.mock_data.RenderTrees;
import com.korur.oba.apps.kaya.support.AbstractVersionIT;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /path-mappings/comparison on PostgreSQL: every member reads one row per source with a cell per
 * provider in enum order, the counts follow the seeded versions, a row that is part of a file has a null
 * count, versions of another organization count 0, and the endpoint refuses more than 20 ids, a caller
 * without a JWT and a caller of another organization.
 */
class PathMappingControllerIT extends AbstractVersionIT {

    private static final String URL = "/kaya/path-mappings/comparison";
    private static final String RULES_ROW = "$.data[?(@.kind == 'RULE')]";

    private UUID packVersionId;

    @BeforeEach
    void setUp() {
        initTenant();
        packVersionId = approvedVersion(insertPack(tenant.organization(), "mapping"), 1);
        renderService.parse(tenant.organization().getId(), packVersionId, everyKind());
    }

    @Test
    void getProviderComparison_seededVersion_countsTheFilesOfEachSource() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(URL + "?versionId=" + packVersionId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath(RULES_ROW + ".count", contains(2)))
                .andExpect(jsonPath("$.data[?(@.kind == 'GUARDRAIL')].count", contains(1)))
                .andExpect(jsonPath("$.data[?(@.kind == 'REFERENCED')].count", contains(5)))
                .andExpect(jsonPath("$.data[?(@.kind == 'HOOK')].count", contains(2)));
    }

    @Test
    void getProviderComparison_partOfAFile_hasNoCountExceptTheOpenaiFileThatIsAFileOfItsOwn() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(URL + "?versionId=" + packVersionId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.kind == 'SETTINGS')].count", contains(nullValue(), nullValue(), nullValue())))
                .andExpect(jsonPath("$.data[?(@.kind == 'SKILL_EXTRA')].count", contains(nullValue(), nullValue(), nullValue(), equalTo(1))));
    }

    @Test
    void getProviderComparison_everyRow_hasACellPerProviderInEnumOrder() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(URL), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].source").value(".agents/AGENTS.md"))
                .andExpect(jsonPath("$.data[0].providers.length()").value(4))
                .andExpect(jsonPath("$.data[0].providers[0].provider").value("CLAUDE_CODE"))
                .andExpect(jsonPath("$.data[0].providers[0].path").value("AGENTS.md"))
                .andExpect(jsonPath("$.data[0].providers[0].delivery").value("SHORTCUT"))
                .andExpect(jsonPath("$.data[0].providers[1].provider").value("CODEX"))
                .andExpect(jsonPath("$.data[0].providers[2].provider").value("CURSOR"))
                .andExpect(jsonPath("$.data[0].providers[3].provider").value("GEMINI_CLI"))
                .andExpect(jsonPath("$.data[0].tools").doesNotExist())
                .andExpect(jsonPath("$.data[0].providers[0].tool").doesNotExist())
                .andExpect(jsonPath("$.data[0].count").doesNotExist())
                .andExpect(jsonPath("$.data[?(@.kind == 'RULE')].providers[1].delivery", contains("NOT_READ")))
                .andExpect(jsonPath("$.data[?(@.kind == 'RULE')].providers[1].path", contains(nullValue())));
    }

    @Test
    void getProviderComparison_unknownAndForeignVersions_countZero() throws Exception {
        // Arrange
        Tenant other = newTenant();
        UUID foreignVersion = approvedVersion(insertPack(other.organization(), "foreign"), 1);
        renderService.parse(other.organization().getId(), foreignVersion, everyKind());

        // Act and assert
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(URL + "?versionId=" + foreignVersion
                        + "&versionId=" + UUID.randomUUID()), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath(RULES_ROW + ".count", contains(0)));
    }

    @Test
    void getProviderComparison_moreThan20VersionIds_answers422() throws Exception {
        StringBuilder query = new StringBuilder(URL + "?versionId=" + packVersionId);
        for (int index = 0; index < 20; index++) {
            query.append("&versionId=").append(UUID.randomUUID());
        }

        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(query.toString()), member, null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    void getProviderComparison_withoutJwt_answers401() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get(URL).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getProviderComparison_userOfAnotherOrganization_answers403() throws Exception {
        RequestPostProcessor outsider = jwtOf(newTenant().owner().getUser());

        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(URL + "?versionId=" + packVersionId), outsider, null))
                .andExpect(status().isForbidden());
    }

    @Test
    void getProviderComparison_removedPathMappingsEndpoints_answer404() throws Exception {
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/kaya/path-mappings"), member, null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/kaya/path-mappings/tools"), member, null))
                .andExpect(status().isNotFound());
    }

    private static List<SourceFile> everyKind() {
        List<SourceFile> tree = new ArrayList<>(RenderTrees.base());
        tree.add(SourceFile.of(".agents/workflows/ship.md", FileMode.FILE, utf8("# Ship\n")));
        tree.add(SourceFile.of(".agents/rules/guardrails/protect-secrets.md", FileMode.FILE, utf8("---\ntype: PERMISSION\ncategory: SECURITY\n"
                + "description: Keep secrets out of sessions\nguardType: FILE\ndecision: DENY\npatterns:\n  - ./.env\n---\nNever read secret files.\n")));
        return tree;
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
