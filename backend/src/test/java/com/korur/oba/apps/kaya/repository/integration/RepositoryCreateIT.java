package com.korur.oba.apps.kaya.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.support.AbstractVersionIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Connecting a repository over HTTP: the repository and its first release are written together,
 * so a refusal leaves neither behind, and what the organization already has decides the answer.
 */
class RepositoryCreateIT extends AbstractVersionIT {

    private static final String PATH = "/kaya/repositories";

    @BeforeEach
    void setUp() {
        initTenant();
    }

    private String remote() {
        return "github.com/o" + uniqueSuffix() + "/village";
    }

    private static String body(String remoteUrl) {
        return "{\"remoteUrl\":\"" + remoteUrl + "\"}";
    }

    private ResultActions create(org.springframework.test.web.servlet.request.RequestPostProcessor caller, String body)
            throws Exception {
        return mockMvc.perform(in(tenant, post(PATH), caller, body));
    }

    /** A required pack with one approved version, the way the organization pack is delivered. */
    private UUID requiredPackWithVersion() {
        UUID pack = packWith("org-" + uniqueSuffix(), "AGENTS.md", "# Agents\n");
        jdbcTemplate.update("UPDATE kaya.packs SET required = true WHERE id = ?", pack);
        return pack;
    }

    private long repositoryCount() {
        return count("SELECT count(*) FROM kaya.repositories WHERE organization_id = ?", tenant.organization().getId());
    }

    private long releaseCount() {
        return count("SELECT count(*) FROM kaya.releases r JOIN kaya.repositories p ON p.id = r.repository_id "
                + "WHERE p.organization_id = ?", tenant.organization().getId());
    }

    private void assertNothingWritten() {
        assertEquals(0L, repositoryCount());
        assertEquals(0L, releaseCount());
    }

    private String machineToken(Tenant of) throws Exception {
        Person developer = signIn(of, "dev");
        MvcResult created = mockMvc.perform(in(of, post("/kaya/machines"), developer.jwt(),
                        "{\"machineName\":\"m-" + uniqueSuffix() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(created, "$.data.token");
    }

    @Test
    void createRepository_asOwner_answers201WithReleaseOneComposingTheRequiredPack() throws Exception {
        UUID pack = requiredPackWithVersion();
        String remote = remote();

        create(owner, "{\"remoteUrl\":\"https://" + remote + "\",\"name\":\" Village \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.repository.remoteUrl").value(remote))
                .andExpect(jsonPath("$.data.repository.name").value("Village"))
                .andExpect(jsonPath("$.data.repository.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.release.number").value(1));

        assertEquals(1L, repositoryCount());
        assertEquals(1L, releaseCount());
        MvcResult releases = mockMvc.perform(in(tenant, get(PATH), member, null)).andExpect(status().isOk()).andReturn();
        String repositoryId = read(releases, "$.data[0].id");
        mockMvc.perform(in(tenant, get(PATH + "/" + repositoryId + "/releases/1"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.files[*].path").value(org.hamcrest.Matchers.hasItem("AGENTS.md")))
                .andExpect(jsonPath("$.data.files[?(@.path == 'AGENTS.md')].ownerId")
                        .value(org.hamcrest.Matchers.hasItem(pack.toString())));
    }

    @Test
    void createRepository_organizationWithoutARequiredPack_answers409KayCfg038AndWritesNothing() throws Exception {
        create(owner, body(remote()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAY_CFG_038"));

        assertNothingWritten();
    }

    @Test
    void createRepository_requiredPackWithoutAnApprovedVersion_answers409KayCfg038AndWritesNothing() throws Exception {
        UUID pack = insertPack(tenant.organization(), "unapproved-" + uniqueSuffix());
        jdbcTemplate.update("UPDATE kaya.packs SET required = true WHERE id = ?", pack);

        create(owner, body(remote()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAY_CFG_038"));

        assertNothingWritten();
    }

    @Test
    void createRepository_afterTheRequiredPackIsApproved_answers201WithReleaseOne() throws Exception {
        UUID pack = insertPack(tenant.organization(), "later-" + uniqueSuffix());
        jdbcTemplate.update("UPDATE kaya.packs SET required = true WHERE id = ?", pack);
        String remote = remote();
        create(owner, body("https://" + remote)).andExpect(status().isConflict());
        assertNothingWritten();

        insertFiles(tenant.organization(), approvedVersion(pack, 1), "AGENTS.md", "# Agents\n");
        create(owner, body("https://" + remote))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.release.number").value(1));

        assertEquals(1L, repositoryCount());
    }

    @Test
    void createRepository_activeDuplicateInAnotherForm_answers409KayVal018WithIdAndStatus() throws Exception {
        requiredPackWithVersion();
        String owner1 = "o" + uniqueSuffix();
        MvcResult first = create(owner, body("https://github.com/" + owner1 + "/Village.git"))
                .andExpect(status().isCreated()).andReturn();
        String repositoryId = read(first, "$.data.repository.id");

        create(owner, body("git@GitHub.com:" + owner1 + "/village"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAY_VAL_018"))
                .andExpect(jsonPath("$.error.errorValues.repositoryId").value(repositoryId))
                .andExpect(jsonPath("$.error.errorValues.status").value("ACTIVE"));

        assertEquals(1L, repositoryCount());
        assertEquals(1L, releaseCount());
    }

    @Test
    void createRepository_archivedDuplicate_answers409KayVal018WithArchivedStatus() throws Exception {
        requiredPackWithVersion();
        String remote = remote();
        MvcResult first = create(owner, body("https://" + remote)).andExpect(status().isCreated()).andReturn();
        String repositoryId = read(first, "$.data.repository.id");
        jdbcTemplate.update("UPDATE kaya.repositories SET status = 'ARCHIVED' WHERE id = ?::uuid", repositoryId);

        create(owner, body("https://" + remote))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAY_VAL_018"))
                .andExpect(jsonPath("$.error.errorValues.repositoryId").value(repositoryId))
                .andExpect(jsonPath("$.error.errorValues.status").value("ARCHIVED"));

        assertEquals(1L, repositoryCount());
    }

    @Test
    void createRepository_invalidRemote_answers400WithoutEchoingItAndWritesNothing() throws Exception {
        requiredPackWithVersion();

        MvcResult result = create(owner, body("https://tok3n@github.com/solo"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GEN_API_001"))
                .andReturn();

        assertTrue(!result.getResponse().getContentAsString().contains("tok3n"));
        assertNothingWritten();
    }

    @Test
    void createRepository_blankRemote_answers422() throws Exception {
        requiredPackWithVersion();

        create(owner, body("  "))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));

        assertNothingWritten();
    }

    @Test
    void createRepository_asAdminAndAsMember_answers403AndWritesNothing() throws Exception {
        requiredPackWithVersion();

        create(admin, body(remote())).andExpect(status().isForbidden());
        create(member, body(remote())).andExpect(status().isForbidden());

        assertNothingWritten();
    }

    @Test
    void createRepository_sameRemoteInASecondOrganization_connects() throws Exception {
        requiredPackWithVersion();
        String remote = remote();
        create(owner, body("https://" + remote)).andExpect(status().isCreated());

        Tenant other = newTenant();
        UUID pack = packWithIn(other);
        mockMvc.perform(in(other, post(PATH), jwtOf(other.owner().getUser()), body("https://" + remote)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.release.number").value(1));

        assertEquals(1L, count("SELECT count(*) FROM kaya.repositories WHERE organization_id = ?",
                other.organization().getId()));
        assertTrue(pack != null);
    }

    @Test
    void createRepository_thenDeliveryListsItAndIngestRecordsIntoTheSameRow() throws Exception {
        requiredPackWithVersion();
        String remote = remote();
        MvcResult created = create(owner, body("https://" + remote)).andExpect(status().isCreated()).andReturn();
        String repositoryId = read(created, "$.data.repository.id");
        String token = machineToken(tenant);

        mockMvc.perform(get("/kaya/delivery/repositories").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.repositories.length()").value(1))
                .andExpect(jsonPath("$.data.repositories[0].remoteUrl").value(remote));

        String session = "sess-" + uniqueSuffix();
        String machineName = jdbcTemplate.queryForObject("SELECT machine_name FROM kaya.machines WHERE organization_id = ?",
                String.class, tenant.organization().getId());
        String batch = "{\"sessionId\":\"" + session + "\",\"repository\":{\"remoteUrl\":\"git@" + remote.replaceFirst("/", ":")
                + ".git\",\"name\":\"scratch\"},\"machine\":{\"machineName\":\"" + machineName + "\"},\"summary\":{},"
                + "\"events\":[{\"seq\":1,\"at\":\"2026-10-20T09:00:01Z\",\"event\":\"UserPromptSubmit\"}]}";
        mockMvc.perform(post("/kaya/ingest/batches").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(batch))
                .andExpect(status().isOk());

        assertEquals(1L, repositoryCount());
        assertEquals(repositoryId, jdbcTemplate.queryForObject(
                "SELECT repository_id::text FROM kaya.sessions WHERE session_id = ?", String.class, session));
    }

    /** A required pack with an approved version in another tenant, written the way {@link #requiredPackWithVersion()} does. */
    private UUID packWithIn(Tenant of) {
        UUID pack = insertPack(of.organization(), "org-" + uniqueSuffix());
        insertFiles(of.organization(), approvedVersion(pack, 1), "AGENTS.md", "# Agents\n");
        jdbcTemplate.update("UPDATE kaya.packs SET required = true WHERE id = ?", pack);
        return pack;
    }
}
