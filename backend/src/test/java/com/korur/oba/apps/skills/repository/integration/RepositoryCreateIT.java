package com.korur.oba.apps.skills.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.support.AbstractVersionIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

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

    private static final String PATH = "/skills/repositories";

    @BeforeEach
    void setUp() {
        initTenant();
    }

    /** A remote no organization has connected yet, without a scheme. */
    private String aNewRemote() {
        return "github.com/o" + uniqueSuffix() + "/village";
    }

    /** The body of a connect request for the given remote, without a name. */
    private static String aConnectRequestFor(String remoteUrl) {
        return "{\"remoteUrl\":\"" + remoteUrl + "\"}";
    }

    /** A required pack with one approved version, the way the organization pack is delivered. */
    private UUID anApprovedRequiredPack() {
        UUID pack = packWith("org-" + uniqueSuffix(), "AGENTS.md", "# Agents\n");
        jdbcTemplate.update("UPDATE skills.packs SET required = true WHERE id = ?", pack);
        return pack;
    }

    /** A required pack with an approved version in another tenant, written the way {@link #anApprovedRequiredPack()} does. */
    private UUID anApprovedRequiredPackIn(Tenant of) {
        UUID pack = insertPack(of.organization(), "org-" + uniqueSuffix());
        insertFiles(of.organization(), approvedVersion(pack, 1), "AGENTS.md", "# Agents\n");
        jdbcTemplate.update("UPDATE skills.packs SET required = true WHERE id = ?", pack);
        return pack;
    }

    /** A machine of the tenant, registered by a developer, as the bearer token it delivers and ingests with. */
    private String aMachineTokenFor(Tenant of) throws Exception {
        Person developer = signIn(of, "dev");
        MvcResult registeredMachine = mockMvc.perform(in(of, post("/skills/machines"), developer.jwt(),
                        "{\"machineName\":\"m-" + uniqueSuffix() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(registeredMachine, "$.data.token");
    }

    /** The signed-in caller of the tenant who holds this role; the tenant has an owner, an admin and a member. */
    private RequestPostProcessor theCallerWhoIsA(OrganizationMemberRole role) {
        return switch (role) {
            case OWNER -> owner;
            case ADMIN -> admin;
            case MEMBER -> member;
            case GUEST -> throw new IllegalArgumentException("The test tenant has no guest");
        };
    }

    private long repositoryCount() {
        return count("SELECT count(*) FROM skills.repositories WHERE organization_id = ?", tenant.organization().getId());
    }

    private long releaseCount() {
        return count("SELECT count(*) FROM skills.releases r JOIN skills.repositories p ON p.id = r.repository_id "
                + "WHERE p.organization_id = ?", tenant.organization().getId());
    }

    /** A pack of this organization, not required, with one approved version. */
    private UUID anApprovedChosenPack() {
        return packWith("korur-" + uniqueSuffix(), "AGENTS.md", "# Korur\n");
    }

    /** The body of a connect request for the remote that chooses these packs, each at the root. */
    private static String aConnectRequestChoosing(String remoteUrl, UUID... packIds) {
        StringBuilder items = new StringBuilder();
        // Every chosen pack becomes one item of the list.
        for (int index = 0; index < packIds.length; index++) {
            if (index > 0) {
                items.append(",");
            }
            items.append("{\"packId\":\"").append(packIds[index]).append("\"}");
        }
        return "{\"remoteUrl\":\"" + remoteUrl + "\",\"packs\":[" + items + "]}";
    }

    private long repositoryPackCount() {
        return count("SELECT count(*) FROM skills.repository_packs rp JOIN skills.repositories r ON r.id = rp.repository_id "
                + "WHERE r.organization_id = ?", tenant.organization().getId());
    }

    @Nested
    @DisplayName("Connecting a repository over HTTP")
    class CreateRepository {

        @Test
        @DisplayName("An owner connects a repository by its remote, and it gets release 1 made of the required pack")
        void owner_connectsARepositoryWithReleaseOneOfTheRequiredPack() throws Exception {
            // Arrange: the organization requires a pack with an approved AGENTS.md.
            UUID requiredPack = anApprovedRequiredPack();
            String remote = aNewRemote();

            // Act and Assert: the owner connects the remote with a padded name and gets the ACTIVE repository with release 1.
            mockMvc.perform(in(tenant, post(PATH), owner, "{\"remoteUrl\":\"https://" + remote + "\",\"name\":\" Village \"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.repository.remoteUrl").value(remote))
                    .andExpect(jsonPath("$.data.repository.name").value("Village"))
                    .andExpect(jsonPath("$.data.repository.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.data.release.number").value(1));

            // Assert: one repository and one release are stored.
            assertEquals(1L, repositoryCount());
            assertEquals(1L, releaseCount());
            // Assert: release 1, as a member reads it, holds the required pack's AGENTS.md.
            MvcResult repositoryList = mockMvc.perform(in(tenant, get(PATH), member, null)).andExpect(status().isOk()).andReturn();
            String repositoryId = read(repositoryList, "$.data[0].id");
            mockMvc.perform(in(tenant, get(PATH + "/" + repositoryId + "/releases/1"), member, null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.files[*].path").value(org.hamcrest.Matchers.hasItem("AGENTS.md")))
                    .andExpect(jsonPath("$.data.files[?(@.path == 'AGENTS.md')].ownerId")
                            .value(org.hamcrest.Matchers.hasItem(requiredPack.toString())));
        }

        @Test
        @DisplayName("A connect that composes no pack, required or chosen, is refused (409 SKL_CFG_038), and nothing is written")
        void connectComposingNoPack_isRefusedAndNothingIsWritten() throws Exception {
            // Arrange: the organization requires no pack.

            // Act and Assert: the owner's connect is refused as having nothing approved.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor(aNewRemote())))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_CFG_038"));

            // Assert: no repository and no release are stored.
            assertEquals(0L, repositoryCount());
            assertEquals(0L, releaseCount());
        }

        @Test
        @DisplayName("A required pack without an approved version, with no chosen pack, gives nothing to release, so the connect is refused (409 SKL_CFG_038) and nothing is written")
        void requiredPackWithoutAnApprovedVersion_isRefusedAndNothingIsWritten() throws Exception {
            // Arrange: the organization requires a pack that has no approved version.
            UUID unapprovedPack = insertPack(tenant.organization(), "unapproved-" + uniqueSuffix());
            jdbcTemplate.update("UPDATE skills.packs SET required = true WHERE id = ?", unapprovedPack);

            // Act and Assert: the owner's connect is refused as having nothing approved.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor(aNewRemote())))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_CFG_038"));

            // Assert: no repository and no release are stored.
            assertEquals(0L, repositoryCount());
            assertEquals(0L, releaseCount());
        }

        @Test
        @DisplayName("A remote refused for lack of an approved version connects with release 1 once the required pack is approved")
        void refusedRemote_connectsOnceTheRequiredPackIsApproved() throws Exception {
            // Arrange
            // The organization requires a pack that has no approved version yet.
            UUID laterApprovedPack = insertPack(tenant.organization(), "later-" + uniqueSuffix());
            jdbcTemplate.update("UPDATE skills.packs SET required = true WHERE id = ?", laterApprovedPack);
            String remote = aNewRemote();
            // The owner's first connect is refused and writes nothing.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("https://" + remote))).andExpect(status().isConflict());
            assertEquals(0L, repositoryCount());
            assertEquals(0L, releaseCount());
            // Then the required pack gets an approved version.
            insertFiles(tenant.organization(), approvedVersion(laterApprovedPack, 1), "AGENTS.md", "# Agents\n");

            // Act and Assert: the owner connects the same remote again and gets release 1.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("https://" + remote)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.release.number").value(1));

            // Assert: one repository is stored.
            assertEquals(1L, repositoryCount());
        }

        @Test
        @DisplayName("The same remote written another way is refused (409 SKL_VAL_019), naming the active repository it already is")
        void sameRemoteWrittenDifferently_isRefusedNamingTheActiveRepository() throws Exception {
            // Arrange: the organization requires an approved pack and has connected the remote over HTTPS.
            anApprovedRequiredPack();
            String remoteOwner = "o" + uniqueSuffix();
            MvcResult firstConnect = mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("https://github.com/" + remoteOwner + "/Village.git")))
                    .andExpect(status().isCreated()).andReturn();
            String repositoryId = read(firstConnect, "$.data.repository.id");

            // Act and Assert: the owner connects the same remote over SSH, in other case, and is refused with the repository and ACTIVE.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("git@GitHub.com:" + remoteOwner + "/village")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_VAL_019"))
                    .andExpect(jsonPath("$.error.errorValues.repositoryId").value(repositoryId))
                    .andExpect(jsonPath("$.error.errorValues.status").value("ACTIVE"));

            // Assert: still one repository and one release.
            assertEquals(1L, repositoryCount());
            assertEquals(1L, releaseCount());
        }

        @Test
        @DisplayName("The remote of an archived repository is refused (409 SKL_VAL_019) with the repository and its ARCHIVED status")
        void remoteOfAnArchivedRepository_isRefusedNamingItAsArchived() throws Exception {
            // Arrange: the organization requires an approved pack and has connected the remote, then archived it.
            anApprovedRequiredPack();
            String remote = aNewRemote();
            MvcResult firstConnect = mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("https://" + remote)))
                    .andExpect(status().isCreated()).andReturn();
            String repositoryId = read(firstConnect, "$.data.repository.id");
            jdbcTemplate.update("UPDATE skills.repositories SET status = 'ARCHIVED' WHERE id = ?::uuid", repositoryId);

            // Act and Assert: the owner connects the remote again and is refused with the repository and ARCHIVED.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("https://" + remote)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_VAL_019"))
                    .andExpect(jsonPath("$.error.errorValues.repositoryId").value(repositoryId))
                    .andExpect(jsonPath("$.error.errorValues.status").value("ARCHIVED"));

            // Assert: still one repository.
            assertEquals(1L, repositoryCount());
        }

        @Test
        @DisplayName("A remote Skills does not accept is refused (400 GEN_API_001) without echoing it, and nothing is written")
        void unacceptedRemote_isRefusedWithoutEchoingIt() throws Exception {
            // Arrange: the organization requires an approved pack.
            anApprovedRequiredPack();

            // Act: the owner connects a remote with a token and only one path part.
            MvcResult refusal = mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("https://tok3n@github.com/solo")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_001"))
                    .andReturn();

            // Assert: the answer does not carry the token, and no repository or release is stored.
            assertTrue(!refusal.getResponse().getContentAsString().contains("tok3n"));
            assertEquals(0L, repositoryCount());
            assertEquals(0L, releaseCount());
        }

        @Test
        @DisplayName("A blank remote is refused as an invalid field (422 GEN_VAL_001), and nothing is written")
        void blankRemote_isRefusedAsAnInvalidField() throws Exception {
            // Arrange: the organization requires an approved pack.
            anApprovedRequiredPack();

            // Act and Assert: the owner's connect with a blank remote is refused as an invalid field.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("  ")))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));

            // Assert: no repository and no release are stored.
            assertEquals(0L, repositoryCount());
            assertEquals(0L, releaseCount());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = OrganizationMemberRole.class, names = {"ADMIN", "MEMBER"})
        @DisplayName("Only an owner may connect a repository: an admin or a member is refused (403) and nothing is written")
        void nonOwner_mayNotConnectARepository(OrganizationMemberRole role) throws Exception {
            // Arrange: the organization requires an approved pack.
            anApprovedRequiredPack();

            // Act and Assert: a caller who is not the owner is refused.
            mockMvc.perform(in(tenant, post(PATH), theCallerWhoIsA(role), aConnectRequestFor(aNewRemote())))
                    .andExpect(status().isForbidden());

            // Assert: no repository and no release are stored.
            assertEquals(0L, repositoryCount());
            assertEquals(0L, releaseCount());
        }

        @Test
        @DisplayName("A remote another organization has connected can still be connected in this one, with its own release 1")
        void remoteOfAnotherOrganization_connectsInThisOneToo() throws Exception {
            // Arrange
            // This organization requires an approved pack and has connected the remote.
            anApprovedRequiredPack();
            String remote = aNewRemote();
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("https://" + remote))).andExpect(status().isCreated());
            // A second organization requires an approved pack of its own.
            Tenant other = newTenant();
            anApprovedRequiredPackIn(other);

            // Act and Assert: the second organization's owner connects the same remote and gets release 1.
            mockMvc.perform(in(other, post(PATH), jwtOf(other.owner().getUser()), aConnectRequestFor("https://" + remote)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.release.number").value(1));

            // Assert: the second organization has one repository.
            assertEquals(1L, count("SELECT count(*) FROM skills.repositories WHERE organization_id = ?",
                    other.organization().getId()));
        }

        @Test
        @DisplayName("A connected repository is listed for delivery, and ingest of the same remote records into it rather than adding another")
        void connectedRepository_isDeliveredAndIngestRecordsIntoIt() throws Exception {
            // Arrange
            // The organization requires an approved pack and the owner has connected the remote over HTTPS.
            anApprovedRequiredPack();
            String remote = aNewRemote();
            MvcResult connect = mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestFor("https://" + remote)))
                    .andExpect(status().isCreated()).andReturn();
            String repositoryId = read(connect, "$.data.repository.id");
            // A developer's machine is registered in the organization.
            String token = aMachineTokenFor(tenant);

            // Act and Assert: the machine's delivery list holds exactly the connected repository.
            mockMvc.perform(get("/skills/delivery/repositories").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.repositories.length()").value(1))
                    .andExpect(jsonPath("$.data.repositories[0].remoteUrl").value(remote));

            // Act: the machine ingests a session for the same remote, written over SSH under another name.
            String session = "sess-" + uniqueSuffix();
            String machineName = jdbcTemplate.queryForObject("SELECT machine_name FROM skills.machines WHERE organization_id = ?",
                    String.class, tenant.organization().getId());
            String batch = "{\"sessionId\":\"" + session + "\",\"repository\":{\"remoteUrl\":\"git@" + remote.replaceFirst("/", ":")
                    + ".git\",\"name\":\"scratch\"},\"machine\":{\"machineName\":\"" + machineName + "\"},\"summary\":{},"
                    + "\"events\":[{\"seq\":1,\"at\":\"2026-10-20T09:00:01Z\",\"event\":\"UserPromptSubmit\"}]}";
            mockMvc.perform(post("/skills/ingest/batches").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content(batch))
                    .andExpect(status().isOk());

            // Assert: still one repository, and the session is recorded into the connected one.
            assertEquals(1L, repositoryCount());
            assertEquals(repositoryId, jdbcTemplate.queryForObject(
                    "SELECT repository_id::text FROM skills.sessions WHERE session_id = ?", String.class, session));
        }

        @Test
        @DisplayName("Without a required pack, an approved chosen pack connects the repository with release 1 and one stored pack row")
        void approvedChosenPackWithoutARequiredPack_connectsWithReleaseOneAndOnePackRow() throws Exception {
            // Arrange: the organization requires no pack, and has one approved pack the owner will choose.
            UUID chosenPack = anApprovedChosenPack();

            // Act and Assert: the owner connects the remote choosing that pack and gets release 1.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestChoosing("https://" + aNewRemote(), chosenPack)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.release.number").value(1));

            // Assert: one repository, one release and one pack row naming the chosen pack at position 0.
            assertEquals(1L, repositoryCount());
            assertEquals(1L, releaseCount());
            assertEquals(1L, repositoryPackCount());
            assertEquals(chosenPack, jdbcTemplate.queryForObject(
                    "SELECT rp.pack_id FROM skills.repository_packs rp JOIN skills.repositories r ON r.id = rp.repository_id "
                            + "WHERE r.organization_id = ? AND rp.position = 0", UUID.class, tenant.organization().getId()));
        }

        @Test
        @DisplayName("A chosen pack without an approved version, with nothing else approved, is refused (409 SKL_CFG_038) and no repository is written")
        void unapprovedChosenPack_isRefusedAndNothingIsWritten() throws Exception {
            // Arrange: the organization requires no pack, and the pack the owner will choose has no approved version.
            UUID unapprovedPack = insertPack(tenant.organization(), "unapproved-" + uniqueSuffix());

            // Act and Assert: the owner's connect is refused as having nothing approved.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestChoosing("https://" + aNewRemote(), unapprovedPack)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_CFG_038"));

            // Assert: no repository, release or pack row is stored.
            assertEquals(0L, repositoryCount());
            assertEquals(0L, releaseCount());
            assertEquals(0L, repositoryPackCount());
        }

        @Test
        @DisplayName("Another organization's pack id is refused as not found (404 SKL_NF_001), and nothing is written")
        void packOfAnotherOrganization_isRefusedAsNotFoundAndNothingIsWritten() throws Exception {
            // Arrange: this organization has an approved required pack, and another organization has an approved pack.
            anApprovedRequiredPack();
            Tenant other = newTenant();
            UUID foreignPack = anApprovedRequiredPackIn(other);

            // Act and Assert: the owner chooses the other organization's pack and gets 404 naming the pack.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestChoosing("https://" + aNewRemote(), foreignPack)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_NF_001"))
                    .andExpect(jsonPath("$.error.errorValues.packId").value(foreignPack.toString()));

            // Assert: no repository, release or pack row is stored.
            assertEquals(0L, repositoryCount());
            assertEquals(0L, releaseCount());
            assertEquals(0L, repositoryPackCount());
        }

        @Test
        @DisplayName("More than 50 chosen packs are refused as an invalid field (422 GEN_VAL_001), and nothing is written")
        void fiftyOnePacks_areRefusedAsAnInvalidField() throws Exception {
            // Arrange: the organization has an approved required pack, and the request lists 51 packs.
            anApprovedRequiredPack();
            UUID[] packIds = new UUID[51];
            // The ids need not exist: the size limit is checked before any lookup.
            for (int index = 0; index < packIds.length; index++) {
                packIds[index] = UUID.randomUUID();
            }

            // Act and Assert: the owner's connect is refused as an invalid field.
            mockMvc.perform(in(tenant, post(PATH), owner, aConnectRequestChoosing("https://" + aNewRemote(), packIds)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));

            // Assert: no repository is stored.
            assertEquals(0L, repositoryCount());
            assertEquals(0L, releaseCount());
        }
    }
}
