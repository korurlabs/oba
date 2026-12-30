package com.korur.oba.apps.skills.release.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

// 2. Third-party
import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.Option;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.render.dto.embedded.SourceFile;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.support.AbstractVersionIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Moving a pack under another parent over HTTP: every repository that composes the pack or a pack
 * below it and whose composition changes gets a new release in the same call; the move is refused,
 * changing and releasing nothing, when the parent is missing, deleted or below the pack, when an
 * override of the pack or a pack below it has no item in the new chain or replaces an item the new
 * chain locks, and when a changed composition breaks a rule.
 */
class PackParentIT extends AbstractVersionIT {

    private static final String RULE = "---\npaths: \"src/**\"\n---\nRule\n";
    private static final String HOOK_GUARDRAIL = "---\ntype: HOOK\ncategory: QUALITY\nevent: PRE_TOOL_USE\nmatcher: Bash\n"
            + "script: pre-bash.sh\n---\nChecks a Bash call.\n";
    private static final String OTHER_RULE = "---\npaths: \"src/**\"\n---\nOther rule\n";

    @BeforeEach
    void setUp() {
        initTenant();
    }

    /** A child pack of the parent with one approved version holding the given files (path, content pairs). */
    private UUID childPackWith(String name, UUID parentPackId, String... pathsAndContents) {
        UUID pack = insertChildPack(tenant.organization(), name, parentPackId);
        insertFiles(tenant.organization(), approvedVersion(pack, 1), pathsAndContents);
        return pack;
    }

    /** The organization pack: always-on AGENTS.md and the settings. */
    private UUID korur() {
        return packWith("korur", "AGENTS.md", "# Korur\n", ".claude/settings.json", SETTINGS);
    }

    private void recordOverride(UUID packId, String item, UUID basePackId) {
        jdbcTemplate.update("INSERT INTO skills.item_overrides (organization_id, version_id, path, base_pack_id, base_version_id) "
                + "VALUES (?, ?, ?, ?, ?)", tenant.organization().getId(), currentVersionOf(packId), item, basePackId,
                currentVersionOf(basePackId));
    }

    private Repository composing(UUID packId) throws Exception {
        Repository repository = saveRepository(tenant.organization());
        mockMvc.perform(in(tenant, put(packsPath(repository)), owner, packIds(packId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.release.number").value(1));
        return repository;
    }

    private static String parentPath(UUID packId) {
        return "/skills/packs/" + packId + "/parent";
    }

    private static String parentBody(UUID parentPackId) {
        return parentPackId == null ? "{\"parentPackId\":null}" : "{\"parentPackId\":\"" + parentPackId + "\"}";
    }

    private UUID parentOf(UUID packId) {
        return jdbcTemplate.queryForObject("SELECT parent_pack_id FROM skills.packs WHERE id = ?", UUID.class, packId);
    }

    private long releasesOf(Repository repository) {
        return count("SELECT count(*) FROM skills.releases WHERE repository_id = ?", repository.getId());
    }

    private List<String> releasedPaths(Repository repository, int number) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get("/skills/repositories/" + repository.getId() + "/releases/" + number),
                        member, null))
                .andExpect(status().isOk())
                .andReturn();
        return list(result, "$.data.files[*].path");
    }

    /** The violations of a refusal as rule@path:first owner. */
    private static List<String> violations(MvcResult result) throws Exception {
        // A field the violation leaves null is not written, so it reads as null instead of failing.
        DocumentContext body = JsonPath.using(Configuration.defaultConfiguration().addOptions(Option.DEFAULT_PATH_LEAF_TO_NULL))
                .parse(result.getResponse().getContentAsString());
        List<String> rules = body.read("$.error.errorValues.violations[*].rule");
        List<String> pairs = new ArrayList<>();
        for (int index = 0; index < rules.size(); index++) {
            Object path = body.read("$.error.errorValues.violations[" + index + "].path");
            List<String> owners = body.read("$.error.errorValues.violations[" + index + "].ownerIds");
            pairs.add(rules.get(index) + "@" + path + ":" + (owners == null || owners.isEmpty() ? "" : owners.get(0)));
        }
        return pairs;
    }

    // --- A move that releases ---

    @Test
    void setParent_packWithADescendant_releasesEveryRepositoryComposingEitherAndNoOther() throws Exception {
        UUID korur = korur();
        UUID javaBackend = childPackWith("java-backend", korur, ".agents/rules/java.md", RULE);
        UUID kagi = childPackWith("kagi", javaBackend, ".agents/rules/kagi.md", RULE);
        UUID operator = childPackWith("kagi-operator", kagi, ".agents/rules/operator.md", RULE);
        Repository kagiRepository = composing(kagi);
        Repository operatorRepository = composing(operator);
        Repository backendRepository = composing(javaBackend);
        assertTrue(releasedPaths(kagiRepository, 1).contains(".agents/rules/java.md"));

        mockMvc.perform(in(tenant, put(parentPath(kagi)), owner, parentBody(korur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.packId").value(kagi.toString()))
                .andExpect(jsonPath("$.data.parentPackId").value(korur.toString()))
                .andExpect(jsonPath("$.data.releaseCount").value(2));

        assertEquals(korur, parentOf(kagi));
        assertEquals(2, releasesOf(kagiRepository));
        assertEquals(2, releasesOf(operatorRepository));
        assertEquals(1, releasesOf(backendRepository));
        List<String> kagiPaths = releasedPaths(kagiRepository, 2);
        assertFalse(kagiPaths.contains(".agents/rules/java.md"), kagiPaths.toString());
        assertTrue(kagiPaths.containsAll(List.of("AGENTS.md", ".claude/settings.json", ".agents/rules/kagi.md")), kagiPaths.toString());
        List<String> operatorPaths = releasedPaths(operatorRepository, 2);
        assertFalse(operatorPaths.contains(".agents/rules/java.md"), operatorPaths.toString());
        assertTrue(operatorPaths.containsAll(List.of(".agents/rules/kagi.md", ".agents/rules/operator.md")), operatorPaths.toString());
        assertEquals(1, count("SELECT count(*) FROM skills.releases WHERE repository_id = ? AND number = 2 AND cause_version_id = ?",
                operatorRepository.getId(), currentVersionOf(operator)));
        mockMvc.perform(in(tenant, get("/skills/packs/" + kagi), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parentPackId").value(korur.toString()));
    }

    @Test
    void setParent_toTheRoot_releasesWithoutTheFormerChain() throws Exception {
        UUID korur = korur();
        UUID kagi = childPackWith("kagi", korur, ".agents/rules/kagi.md", RULE);
        Repository repository = composing(kagi);

        mockMvc.perform(in(tenant, put(parentPath(kagi)), owner, parentBody(null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parentPackId").doesNotExist())
                .andExpect(jsonPath("$.data.releaseCount").value(1));

        assertNull(parentOf(kagi));
        assertEquals(List.of(".agents/rules/kagi.md", ".claude/rules"), releasedPaths(repository, 2));
    }

    @Test
    void setParent_sameParentAsNow_answers200WithoutARelease() throws Exception {
        UUID korur = korur();
        UUID kagi = childPackWith("kagi", korur, ".agents/rules/kagi.md", RULE);
        Repository repository = composing(kagi);

        mockMvc.perform(in(tenant, put(parentPath(kagi)), owner, parentBody(korur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parentPackId").value(korur.toString()))
                .andExpect(jsonPath("$.data.releaseCount").value(0));

        assertEquals(1, releasesOf(repository));
    }

    @Test
    void setParent_overrideWhoseItemTheNewChainAlsoGives_isAllowed() throws Exception {
        UUID korur = packWith("korur", "AGENTS.md", "# Korur\n", ".agents/rules/style.md", RULE);
        UUID javaBackend = childPackWith("java-backend", korur, ".agents/rules/java.md", RULE);
        UUID kagi = childPackWith("kagi", javaBackend, ".agents/rules/style.md", OTHER_RULE);
        recordOverride(kagi, ".agents/rules/style.md", korur);
        Repository repository = composing(kagi);

        mockMvc.perform(in(tenant, put(parentPath(kagi)), owner, parentBody(korur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.releaseCount").value(1));

        assertEquals(2, releasesOf(repository));
    }

    // --- Refusals ---

    @Test
    void setParent_overrideOfThePackOrADescendantWithoutItsItemInTheNewChain_answers422AndMovesNothing() throws Exception {
        UUID korur = korur();
        UUID javaBackend = childPackWith("java-backend", korur, ".agents/rules/style.md", RULE, ".agents/rules/java.md", RULE);
        UUID kagi = childPackWith("kagi", javaBackend, ".agents/rules/style.md", OTHER_RULE);
        recordOverride(kagi, ".agents/rules/style.md", javaBackend);
        UUID operator = childPackWith("kagi-operator", kagi, ".agents/rules/java.md", OTHER_RULE);
        recordOverride(operator, ".agents/rules/java.md", javaBackend);
        Repository repository = composing(operator);

        MvcResult result = mockMvc.perform(in(tenant, put(parentPath(kagi)), owner, parentBody(korur)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_CFG_001"))
                .andReturn();

        List<String> violations = violations(result);
        assertTrue(violations.contains("OVERRIDE_BASE_MISSING@.agents/rules/style.md:" + kagi), violations.toString());
        assertTrue(violations.contains("OVERRIDE_BASE_MISSING@.agents/rules/java.md:" + operator), violations.toString());
        assertEquals(javaBackend, parentOf(kagi));
        assertEquals(1, releasesOf(repository));
    }

    @Test
    void setParent_itemTheNewChainLocks_answers422KayCfg031() throws Exception {
        UUID locked = packWith("locked", "AGENTS.md", "# Locked\n");
        jdbcTemplate.update("UPDATE skills.packs SET required = true WHERE id = ?", locked);
        UUID kagi = packWith("kagi", "AGENTS.md", "# Kagi\n");

        mockMvc.perform(in(tenant, put(parentPath(kagi)), owner, parentBody(locked)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_CFG_031"))
                .andExpect(jsonPath("$.error.errorValues.path").value("AGENTS.md"))
                .andExpect(jsonPath("$.error.errorValues.pack").value(locked.toString()));

        assertNull(parentOf(kagi));
    }

    @Test
    void setParent_compositionThatLosesTheScriptOfAHookGuardrail_answers422AndReleasesNothing() throws Exception {
        UUID korur = insertPack(tenant.organization(), "korur");
        renderService.parse(tenant.organization().getId(), approvedVersion(korur, 1), List.of(
                SourceFile.of(".agents/hooks/pre-bash.sh", FileMode.EXECUTABLE, "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8))));
        UUID hooks = childPackWith("hooks", korur, ".agents/rules/guardrails/attribution.md", HOOK_GUARDRAIL);
        Repository repository = composing(hooks);

        MvcResult result = mockMvc.perform(in(tenant, put(parentPath(hooks)), owner, parentBody(null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_CFG_001"))
                .andReturn();

        assertEquals(List.of("HOOK_SCRIPT_MISSING@.agents/rules/guardrails/attribution.md:"), violations(result));
        assertEquals(korur, parentOf(hooks));
        assertEquals(1, releasesOf(repository));
    }

    @Test
    void setParent_thePackItselfOrAPackBelowIt_answers409KayCfg037() throws Exception {
        UUID korur = korur();
        UUID javaBackend = childPackWith("java-backend", korur, ".agents/rules/java.md", RULE);
        UUID kagi = childPackWith("kagi", javaBackend, ".agents/rules/kagi.md", RULE);
        UUID operator = childPackWith("kagi-operator", kagi, ".agents/rules/operator.md", RULE);

        for (UUID below : List.of(javaBackend, kagi, operator)) {
            mockMvc.perform(in(tenant, put(parentPath(javaBackend)), owner, parentBody(below)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_CFG_037"))
                    .andExpect(jsonPath("$.error.errorValues.packId").value(javaBackend.toString()))
                    .andExpect(jsonPath("$.error.errorValues.parentPackId").value(below.toString()));
        }

        assertEquals(korur, parentOf(javaBackend));
    }

    @Test
    void setParent_unknownForeignOrDeletedParent_answers404NamingTheParent() throws Exception {
        UUID korur = korur();
        UUID kagi = childPackWith("kagi", korur, ".agents/rules/kagi.md", RULE);
        UUID foreign = insertPack(newTenant().organization(), "foreign");
        UUID deleted = insertPack(tenant.organization(), "deleted");
        jdbcTemplate.update("UPDATE skills.packs SET deleted_at = now() WHERE id = ?", deleted);

        for (UUID parent : List.of(UUID.randomUUID(), foreign, deleted)) {
            mockMvc.perform(in(tenant, put(parentPath(kagi)), owner, parentBody(parent)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_NF_001"))
                    .andExpect(jsonPath("$.error.errorValues.packId").value(parent.toString()));
        }

        assertEquals(korur, parentOf(kagi));
    }

    @Test
    void setParent_unknownPack_answers404() throws Exception {
        UUID korur = korur();

        mockMvc.perform(in(tenant, put(parentPath(UUID.randomUUID())), owner, parentBody(korur)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("SKL_NF_001"));
    }

    @Test
    void setParent_memberOrAdmin_answers403AndMovesNothing() throws Exception {
        UUID korur = korur();
        UUID kagi = packWith("kagi", ".agents/rules/kagi.md", RULE);

        mockMvc.perform(in(tenant, put(parentPath(kagi)), member, parentBody(korur))).andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, put(parentPath(kagi)), admin, parentBody(korur))).andExpect(status().isForbidden());

        assertNull(parentOf(kagi));
    }
}
