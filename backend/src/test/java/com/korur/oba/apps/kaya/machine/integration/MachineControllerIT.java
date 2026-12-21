package com.korur.oba.apps.kaya.machine.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

// 2. Third-party
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.jayway.jsonpath.JsonPath;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.dojo.security.token.handler.KayaMachineTokenKindHandler;
import com.korur.oba.dojo.security.token.service.ApiTokenQueryService;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MachineControllerIT extends AbstractTenantIT {

    @Autowired
    private ApiTokenQueryService apiTokenQueryService;

    @Autowired
    private KayaMachineTokenKindHandler kayaMachineTokenKindHandler;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MvcResult createMachine(Tenant tenant, Person person, String machineName) throws Exception {
        return mockMvc.perform(in(tenant, post("/kaya/machines"), person.jwt(), "{\"machineName\":\"" + machineName + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
    }

    private static String sha256Hex(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Authenticates a token as the token chain does: a live token, then an ACTIVE machine.
     */
    private MachinePrincipal authenticate(String token) {
        return (MachinePrincipal) kayaMachineTokenKindHandler.resolvePrincipal(apiTokenQueryService.authenticate(token));
    }

    private void assertTokenRefused(String token) {
        assertThrows(UnauthorizedException.class, () -> authenticate(token));
    }

    /**
     * Records one Kaya session for the machine, as its user's, so the machine counts it.
     */
    private void recordSession(Tenant tenant, String machineId, String userId) {
        String repositoryId = jdbcTemplate.queryForObject("""
                INSERT INTO kaya.repositories (organization_id, name, remote_url, status)
                VALUES (?::uuid, 'repo', ?, 'ACTIVE'::repository_repository_status_enum)
                ON CONFLICT (organization_id, remote_url) DO UPDATE SET status = 'ACTIVE'::repository_repository_status_enum
                RETURNING id::text
                """, String.class, tenant.id(), "github.com/acme/repo");
        jdbcTemplate.update("""
                INSERT INTO kaya.sessions (organization_id, repository_id, machine_id, session_id, title, started_at,
                                           last_event_at, user_id)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, 'a session', now(), now(), ?::uuid)
                """, tenant.id(), repositoryId, machineId, "s-" + UUID.randomUUID(), userId);
    }

    /**
     * The sessionCount of the machine in a list answer: null when the answer hides it.
     */
    private static Object listedSessionCount(MvcResult list, String machineId) throws Exception {
        List<Map<String, Object>> found = JsonPath.read(list.getResponse().getContentAsString(),
                "$.data[?(@.id=='" + machineId + "')]");
        assertEquals(1, found.size());
        return found.get(0).get("sessionCount");
    }

    private static Object detailSessionCount(MvcResult detail) throws Exception {
        Map<String, Object> machine = JsonPath.read(detail.getResponse().getContentAsString(), "$.data");
        return machine.get("sessionCount");
    }

    private MvcResult list(Tenant tenant, org.springframework.test.web.servlet.request.RequestPostProcessor jwt)
            throws Exception {
        return mockMvc.perform(in(tenant, get("/kaya/machines"), jwt, null)).andExpect(status().isOk()).andReturn();
    }

    /**
     * Lists the organization's machines as its ADMIN and counts the SQL statements the listing ran.
     */
    private long countStatementsOfListing(Tenant tenant, int machines) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean statisticsWereEnabled = statistics.isStatisticsEnabled();
        try {
            // Statistics are on for the listing only, so the setup statements are not counted.
            statistics.setStatisticsEnabled(true);
            statistics.clear();
            mockMvc.perform(in(tenant, get("/kaya/machines"), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(machines));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(statisticsWereEnabled);
        }
    }

    private MvcResult detail(Tenant tenant, org.springframework.test.web.servlet.request.RequestPostProcessor jwt,
                             String machineId) throws Exception {
        return mockMvc.perform(in(tenant, get("/kaya/machines/" + machineId), jwt, null))
                .andExpect(status().isOk()).andReturn();
    }

    @Nested
    class SessionCountByReader {

        @Test
        void member_readsCountOfOwnMachineAndZeroWithoutSessions_noneOfAColleaguesMachine() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            Person bob = signIn(tenant, "bob");
            String adasMachine = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");
            String adasIdleMachine = read(createMachine(tenant, ada, "idle"), "$.data.machine.id");
            String bobsMachine = read(createMachine(tenant, bob, "bobs"), "$.data.machine.id");
            recordSession(tenant, adasMachine, ada.userId());
            recordSession(tenant, adasMachine, ada.userId());
            recordSession(tenant, bobsMachine, bob.userId());

            MvcResult list = list(tenant, ada.jwt());

            assertEquals(2, listedSessionCount(list, adasMachine));
            assertEquals(0, listedSessionCount(list, adasIdleMachine));
            assertNull(listedSessionCount(list, bobsMachine));
            assertEquals(3, JsonPath.<List<Object>>read(list.getResponse().getContentAsString(), "$.data").size());
        }

        @Test
        void member_detailOfOwnMachineHasCountAndDetailOfColleaguesMachineHasNone() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            Person bob = signIn(tenant, "bob");
            String adasMachine = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");
            String bobsMachine = read(createMachine(tenant, bob, "bobs"), "$.data.machine.id");
            recordSession(tenant, adasMachine, ada.userId());
            recordSession(tenant, bobsMachine, bob.userId());

            assertEquals(1, detailSessionCount(detail(tenant, ada.jwt(), adasMachine)));
            assertNull(detailSessionCount(detail(tenant, ada.jwt(), bobsMachine)));
        }

        @Test
        void member_readsCountOfMachineOfOwnedAgentButNotOfAnotherAgent() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            String ownedAgent = createAgent(tenant, "Scout", AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAYA");
            String otherAgent = createAgent(tenant, "Other", AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAYA");
            jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                    ada.userId(), ownedAgent);
            String ownedMachine = createAgentMachine(tenant, ownedAgent, "cloud-a");
            String otherMachine = createAgentMachine(tenant, otherAgent, "cloud-b");
            recordSession(tenant, ownedMachine, ownedAgent);
            recordSession(tenant, otherMachine, otherAgent);

            MvcResult list = list(tenant, ada.jwt());

            assertEquals(1, listedSessionCount(list, ownedMachine));
            assertNull(listedSessionCount(list, otherMachine));
            assertEquals(1, detailSessionCount(detail(tenant, ada.jwt(), ownedMachine)));
            assertNull(detailSessionCount(detail(tenant, ada.jwt(), otherMachine)));
        }

        @Test
        void adminAndOwner_readCountOfEveryMachine() throws Exception {
            Tenant tenant = newTenant();
            Person bob = signIn(tenant, "bob");
            String bobsMachine = read(createMachine(tenant, bob, "bobs"), "$.data.machine.id");
            recordSession(tenant, bobsMachine, bob.userId());
            recordSession(tenant, bobsMachine, bob.userId());

            assertEquals(2, listedSessionCount(list(tenant, jwtOf(tenant.admin().getUser())), bobsMachine));
            assertEquals(2, listedSessionCount(list(tenant, jwtOf(tenant.owner().getUser())), bobsMachine));
            assertEquals(2, detailSessionCount(detail(tenant, jwtOf(tenant.admin().getUser()), bobsMachine)));
            assertEquals(2, detailSessionCount(detail(tenant, jwtOf(tenant.owner().getUser()), bobsMachine)));
        }

        private String createAgentMachine(Tenant tenant, String agentId, String machineName) throws Exception {
            return read(mockMvc.perform(in(tenant, post("/kaya/machines"), jwtOf(tenant.admin().getUser()),
                            "{\"machineName\":\"" + machineName + "\",\"userId\":\"" + agentId + "\"}"))
                    .andExpect(status().isCreated()).andReturn(), "$.data.machine.id");
        }
    }

    @Nested
    class CreateMachine {

        @Test
        void ownUser_returnsTokenOnceAndStoresOnlyItsHash() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");

            MvcResult created = createMachine(tenant, ada, "laptop");

            String token = read(created, "$.data.token");
            String machineId = read(created, "$.data.machine.id");
            assertTrue(token.matches("^kyt_[A-Za-z0-9_-]{43}$"), "token format: " + token);
            assertEquals(47, token.length());
            assertEquals(token.substring(0, 12), read(created, "$.data.machine.token.tokenPrefix"));
            assertEquals(ada.userId(), read(created, "$.data.machine.userId"));
            assertEquals("ACTIVE", read(created, "$.data.machine.status"));
            assertEquals(sha256Hex(token), jdbcTemplate.queryForObject(
                    "SELECT token_hash FROM dojo.api_tokens WHERE subject_id = ?::uuid", String.class, machineId));
            assertEquals(0L, count("""
                    SELECT count(*) FROM dojo.api_tokens
                    WHERE subject_id = ?::uuid AND (token_hash = ? OR token_prefix = ?)
                    """, machineId, token, token));
            assertEquals(0L, count("""
                    SELECT count(*) FROM kaya.user_audit_entries WHERE user_id = ?::uuid AND details::text LIKE ?
                    """, ada.userId(), "%" + token + "%"));
            mockMvc.perform(in(tenant, get("/kaya/machines/" + machineId), ada.jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.token").exists())
                    .andExpect(jsonPath("$.data.token.tokenHash").doesNotExist())
                    .andExpect(jsonPath("$.data.token.token").doesNotExist());
        }

        @Test
        void ownUser_tokenAuthenticatesAsMachineAndExpiresInAYear() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");

            MvcResult created = createMachine(tenant, ada, "laptop");

            MachinePrincipal principal = authenticate(read(created, "$.data.token"));
            assertEquals(read(created, "$.data.machine.id"), principal.machineId().toString());
            assertEquals(ada.user().getId(), principal.userId());
            assertEquals(tenant.id(), principal.organizationId().toString());
            assertEquals("laptop", principal.machineName());
            Instant expiresAt = Instant.parse(read(created, "$.data.machine.token.expiresAt"));
            long days = Duration.between(Instant.now(), expiresAt).toDays();
            assertTrue(days >= 364 && days <= 365, "expires in " + days + " days");
        }

        @Test
        void ownUser_writesOneMachineCreatedEntryByTheUser() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");

            MvcResult created = createMachine(tenant, ada, "laptop");

            assertEquals(1L, count("""
                    SELECT count(*) FROM kaya.user_audit_entries
                    WHERE user_id = ?::uuid AND action = 'MACHINE_CREATED' AND actor_kind = 'USER' AND actor_id = ?
                      AND details ->> 'machineId' = ? AND details ->> 'machineName' = 'laptop'
                      AND details ->> 'reactivated' = 'false'
                    """, ada.userId(), ada.user().getId(), read(created, "$.data.machine.id")));
        }

        @Test
        void activeMachineWithSameMachineName_throwsConflictAndLeavesNoSecondToken() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            MvcResult first = createMachine(tenant, ada, "laptop");

            mockMvc.perform(in(tenant, post("/kaya/machines"), ada.jwt(), "{\"machineName\":\"laptop\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAY_VAL_006"))
                    .andExpect(jsonPath("$.error.errorValues.machineId").value(read(first, "$.data.machine.id")));

            assertEquals(1L, count("SELECT count(*) FROM kaya.machines WHERE user_id = ?::uuid", ada.userId()));
            assertEquals(1L, count("SELECT count(*) FROM dojo.api_tokens WHERE kind = 'KAYA_MACHINE' AND user_id = ?::uuid", ada.userId()));
            assertEquals(1L, auditCount(ada.userId(), "MACHINE_CREATED"));
        }

        @Test
        void retiredMachineWithSameMachineName_isReactivatedWithNewToken() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            MvcResult first = createMachine(tenant, ada, "laptop");
            String machineId = read(first, "$.data.machine.id");
            mockMvc.perform(in(tenant, patch("/kaya/machines/" + machineId), ada.jwt(), "{\"status\":\"RETIRED\"}"))
                    .andExpect(status().isOk());

            MvcResult again = createMachine(tenant, ada, "laptop");

            assertEquals(machineId, read(again, "$.data.machine.id"));
            assertEquals("ACTIVE", read(again, "$.data.machine.status"));
            assertNotEquals(read(first, "$.data.token"), read(again, "$.data.token"));
            assertEquals(machineId, authenticate(read(again, "$.data.token")).machineId().toString());
            assertEquals(1L, count("""
                    SELECT count(*) FROM kaya.user_audit_entries
                    WHERE user_id = ?::uuid AND action = 'MACHINE_CREATED' AND details ->> 'reactivated' = 'true'
                    """, ada.userId()));
            assertEquals(1L, count("SELECT count(*) FROM kaya.machines WHERE user_id = ?::uuid", ada.userId()));
        }

        @Test
        void blankMachineName_returnsValidationError() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");

            mockMvc.perform(in(tenant, post("/kaya/machines"), ada.jwt(), "{\"machineName\":\" \"}"))
                    .andExpect(status().isUnprocessableEntity());
            mockMvc.perform(in(tenant, post("/kaya/machines"), ada.jwt(), "{\"machineName\":\"" + "m".repeat(256) + "\"}"))
                    .andExpect(status().isUnprocessableEntity());
        }

        @Test
        void memberWhoNeverSignedIn_createsTheMachineForOwnUser() throws Exception {
            Tenant tenant = newTenant();

            mockMvc.perform(in(tenant, post("/kaya/machines"), jwtOf(tenant.member().getUser()), "{\"machineName\":\"laptop\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.machine.userId").value(tenant.member().getUser().getId().toString()));
        }

        @Test
        void adminForAnotherUser_createsMachineAndRecordsAdminAsActor() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");

            mockMvc.perform(in(tenant, post("/kaya/machines"), jwtOf(tenant.admin().getUser()),
                            "{\"machineName\":\"build-box\",\"userId\":\"" + ada.userId() + "\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.machine.userId").value(ada.userId()));

            assertEquals(1L, count("""
                    SELECT count(*) FROM kaya.user_audit_entries
                    WHERE user_id = ?::uuid AND action = 'MACHINE_CREATED' AND actor_id = ?
                    """, ada.userId(), tenant.admin().getUser().getId()));
        }

        @Test
        void memberForAnotherUser_returnsForbiddenAndCreatesNothing() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            Person bob = signIn(tenant, "bob");

            mockMvc.perform(in(tenant, post("/kaya/machines"), bob.jwt(),
                            "{\"machineName\":\"x\",\"userId\":\"" + ada.userId() + "\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"));

            assertEquals(0L, count("SELECT count(*) FROM kaya.machines WHERE user_id = ?::uuid", ada.userId()));
        }

        @Test
        void userOfAnotherOrganization_returnsNotFound() throws Exception {
            Tenant tenant = newTenant();
            Tenant foreign = newTenant();
            Person stranger = signIn(foreign, "eve");

            mockMvc.perform(in(tenant, post("/kaya/machines"), jwtOf(tenant.admin().getUser()),
                            "{\"machineName\":\"x\",\"userId\":\"" + stranger.userId() + "\"}"))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    class Authenticate {

        @Test
        void malformedOrUnknownToken_isRefused() throws Exception {
            assertTokenRefused(null);
            assertTokenRefused("");
            assertTokenRefused("garbage");
            assertTokenRefused("kyt_" + "A".repeat(42));
            assertTokenRefused("xyz_" + "A".repeat(43));
            assertTokenRefused("kyt_" + "A".repeat(43));
        }

        @Test
        void tokenPresentedWithChangedCase_isRefused() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            String token = read(createMachine(tenant, ada, "laptop"), "$.data.token");

            assertTokenRefused("kyt_" + token.substring(4).toUpperCase().replace('-', 'A'));
        }

        @Test
        void expiredToken_isRefused() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            MvcResult created = createMachine(tenant, ada, "laptop");
            jdbcTemplate.update("UPDATE dojo.api_tokens SET expires_at = now() - interval '1 second' WHERE subject_id = ?::uuid",
                    read(created, "$.data.machine.id"));

            assertTokenRefused(read(created, "$.data.token"));
        }

        @Test
        void tokenOfRetiredMachine_isRefusedEvenWhenNotRevoked() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            MvcResult created = createMachine(tenant, ada, "laptop");
            jdbcTemplate.update("UPDATE kaya.machines SET status = 'RETIRED' WHERE id = ?::uuid",
                    read(created, "$.data.machine.id"));

            assertTokenRefused(read(created, "$.data.token"));
        }
    }

    @Nested
    class RotateToken {

        @Test
        void self_replacesTokenKeepsOneLiveTokenAndRecordsRotation() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            MvcResult created = createMachine(tenant, ada, "laptop");
            String machineId = read(created, "$.data.machine.id");
            String oldToken = read(created, "$.data.token");

            MvcResult rotated = mockMvc.perform(in(tenant, post("/kaya/machines/" + machineId + "/token"), ada.jwt(), null))
                    .andExpect(status().isCreated())
                    .andReturn();

            String newToken = read(rotated, "$.data.token");
            assertTrue(newToken.matches("^kyt_[A-Za-z0-9_-]{43}$"));
            assertNotEquals(oldToken, newToken);
            assertEquals(newToken.substring(0, 12), read(rotated, "$.data.tokenPrefix"));
            assertTokenRefused(oldToken);
            assertEquals(machineId, authenticate(newToken).machineId().toString());
            assertEquals(1L, count("SELECT count(*) FROM dojo.api_tokens WHERE subject_id = ?::uuid AND revoked_at IS NULL", machineId));
            assertEquals(2L, count("SELECT count(*) FROM dojo.api_tokens WHERE subject_id = ?::uuid", machineId));
            assertEquals(sha256Hex(newToken), jdbcTemplate.queryForObject(
                    "SELECT token_hash FROM dojo.api_tokens WHERE id = ?::uuid", String.class, read(rotated, "$.data.tokenId")));
            assertEquals(1L, count("""
                    SELECT count(*) FROM kaya.user_audit_entries
                    WHERE user_id = ?::uuid AND action = 'TOKEN_ROTATED' AND details ->> 'tokenId' = ?
                      AND details ->> 'revokedTokenId' IS NOT NULL
                    """, ada.userId(), read(rotated, "$.data.tokenId")));
        }

        @Test
        void selfWhenNoTokenIsLive_recordsTokenIssued() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            String machineId = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");
            mockMvc.perform(in(tenant, delete("/kaya/machines/" + machineId + "/token"), ada.jwt(), null))
                    .andExpect(status().isOk());

            mockMvc.perform(in(tenant, post("/kaya/machines/" + machineId + "/token"), ada.jwt(), null))
                    .andExpect(status().isCreated());

            assertEquals(1L, auditCount(ada.userId(), "TOKEN_ISSUED"));
            assertEquals(0L, auditCount(ada.userId(), "TOKEN_ROTATED"));
        }

        @Test
        void adminOrOtherMember_returnsForbiddenAndKeepsToken() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            Person bob = signIn(tenant, "bob");
            MvcResult created = createMachine(tenant, ada, "laptop");
            String machineId = read(created, "$.data.machine.id");

            mockMvc.perform(in(tenant, post("/kaya/machines/" + machineId + "/token"), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"));
            mockMvc.perform(in(tenant, post("/kaya/machines/" + machineId + "/token"), jwtOf(tenant.owner().getUser()), null))
                    .andExpect(status().isForbidden());
            mockMvc.perform(in(tenant, post("/kaya/machines/" + machineId + "/token"), bob.jwt(), null))
                    .andExpect(status().isForbidden());

            assertEquals(machineId, authenticate(read(created, "$.data.token")).machineId().toString());
            assertEquals(0L, auditCount(ada.userId(), "TOKEN_ROTATED"));
        }

        @Test
        void retiredMachine_returnsConflict() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            String machineId = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");
            mockMvc.perform(in(tenant, patch("/kaya/machines/" + machineId), ada.jwt(), "{\"status\":\"RETIRED\"}"))
                    .andExpect(status().isOk());

            mockMvc.perform(in(tenant, post("/kaya/machines/" + machineId + "/token"), ada.jwt(), null))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAY_VAL_011"));
        }

        @Test
        void unknownOrForeignMachine_returnsNotFound() throws Exception {
            Tenant tenant = newTenant();
            Tenant foreign = newTenant();
            Person ada = signIn(tenant, "ada");
            Person eve = signIn(foreign, "eve");
            String foreignMachine = read(createMachine(foreign, eve, "laptop"), "$.data.machine.id");

            mockMvc.perform(in(tenant, post("/kaya/machines/" + UUID.randomUUID() + "/token"), ada.jwt(), null))
                    .andExpect(status().isNotFound());
            mockMvc.perform(in(tenant, post("/kaya/machines/" + foreignMachine + "/token"), ada.jwt(), null))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    class RevokeToken {

        @Test
        void adminOrSelf_revokesTokenAndRecordsEntry() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            MvcResult first = createMachine(tenant, ada, "laptop");
            MvcResult second = createMachine(tenant, ada, "desktop");

            mockMvc.perform(in(tenant, delete("/kaya/machines/" + read(first, "$.data.machine.id") + "/token"),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());
            mockMvc.perform(in(tenant, delete("/kaya/machines/" + read(second, "$.data.machine.id") + "/token"), ada.jwt(), null))
                    .andExpect(status().isOk());

            assertTokenRefused(read(first, "$.data.token"));
            assertTokenRefused(read(second, "$.data.token"));
            assertEquals(2L, auditCount(ada.userId(), "TOKEN_REVOKED"));
            mockMvc.perform(in(tenant, get("/kaya/machines/" + read(first, "$.data.machine.id")), ada.jwt(), null))
                    .andExpect(jsonPath("$.data.token").doesNotExist())
                    .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        }

        @Test
        void otherMember_returnsForbiddenAndKeepsToken() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            MvcResult created = createMachine(tenant, ada, "laptop");

            mockMvc.perform(in(tenant, delete("/kaya/machines/" + read(created, "$.data.machine.id") + "/token"),
                            jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isForbidden());

            authenticate(read(created, "$.data.token"));
        }

        @Test
        void noLiveToken_changesNothingAndWritesNoEntry() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            String machineId = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");
            mockMvc.perform(in(tenant, delete("/kaya/machines/" + machineId + "/token"), ada.jwt(), null))
                    .andExpect(status().isOk());

            mockMvc.perform(in(tenant, delete("/kaya/machines/" + machineId + "/token"), ada.jwt(), null))
                    .andExpect(status().isOk());

            assertEquals(1L, auditCount(ada.userId(), "TOKEN_REVOKED"));
        }
    }

    @Nested
    class RetireMachine {

        @Test
        void self_retiresMachineRevokesTokenAndRecordsEntry() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            MvcResult created = createMachine(tenant, ada, "laptop");
            String machineId = read(created, "$.data.machine.id");

            mockMvc.perform(in(tenant, patch("/kaya/machines/" + machineId), ada.jwt(), "{\"status\":\"RETIRED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("RETIRED"))
                    .andExpect(jsonPath("$.data.token").doesNotExist());

            assertTokenRefused(read(created, "$.data.token"));
            assertEquals(1L, count("""
                    SELECT count(*) FROM kaya.user_audit_entries
                    WHERE user_id = ?::uuid AND action = 'MACHINE_RETIRED' AND details ->> 'revokedTokenId' IS NOT NULL
                    """, ada.userId()));
        }

        @Test
        void alreadyRetired_returnsMachineWithoutSecondEntry() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            String machineId = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");
            mockMvc.perform(in(tenant, patch("/kaya/machines/" + machineId), ada.jwt(), "{\"status\":\"RETIRED\"}"))
                    .andExpect(status().isOk());

            mockMvc.perform(in(tenant, patch("/kaya/machines/" + machineId), jwtOf(tenant.admin().getUser()), "{\"status\":\"RETIRED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("RETIRED"));

            assertEquals(1L, auditCount(ada.userId(), "MACHINE_RETIRED"));
        }

        @Test
        void statusActiveOrOtherMember_isRefused() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            String machineId = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");

            mockMvc.perform(in(tenant, patch("/kaya/machines/" + machineId), ada.jwt(), "{\"status\":\"ACTIVE\"}"))
                    .andExpect(status().isUnprocessableEntity());
            mockMvc.perform(in(tenant, patch("/kaya/machines/" + machineId), jwtOf(tenant.member().getUser()),
                            "{\"status\":\"RETIRED\"}"))
                    .andExpect(status().isForbidden());

            assertEquals(0L, auditCount(ada.userId(), "MACHINE_RETIRED"));
        }
    }

    @Nested
    class ReadMachines {

        @Test
        void list_filtersByUserAndStatusInsideTheOrganization() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            Person bob = signIn(tenant, "bob");
            createMachine(tenant, ada, "laptop");
            String retired = read(createMachine(tenant, ada, "old"), "$.data.machine.id");
            createMachine(tenant, bob, "bobs");
            mockMvc.perform(in(tenant, patch("/kaya/machines/" + retired), ada.jwt(), "{\"status\":\"RETIRED\"}"))
                    .andExpect(status().isOk());

            mockMvc.perform(in(tenant, get("/kaya/machines"), jwtOf(tenant.member().getUser()), null))
                    .andExpect(jsonPath("$.data.length()").value(3));
            mockMvc.perform(in(tenant, get("/kaya/machines").param("userId", ada.userId()), jwtOf(tenant.member().getUser()), null))
                    .andExpect(jsonPath("$.data.length()").value(2));
            mockMvc.perform(in(tenant, get("/kaya/machines").param("userId", ada.userId()).param("status", "RETIRED"),
                            jwtOf(tenant.member().getUser()), null))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(retired));
        }

        @Test
        void list_neverShowsMachinesOfAnotherOrganization() throws Exception {
            Tenant tenant = newTenant();
            Tenant foreign = newTenant();
            Person eve = signIn(foreign, "eve");
            createMachine(foreign, eve, "laptop");

            mockMvc.perform(in(tenant, get("/kaya/machines"), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void list_namesWhetherEachMachinesUserIsAPersonOrAnAgent() throws Exception {
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            String personsMachine = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");
            String agentId = createAgent(tenant, "Scout", AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAYA");
            String agentsMachine = read(mockMvc.perform(in(tenant, post("/kaya/machines"), jwtOf(tenant.admin().getUser()),
                            "{\"machineName\":\"cloud\",\"userId\":\"" + agentId + "\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.machine.userKind").value("AGENT"))
                    .andReturn(), "$.data.machine.id");

            // A plain member, who cannot read the agent list, still sees which machine is an agent's.
            mockMvc.perform(in(tenant, get("/kaya/machines"), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[?(@.id=='" + personsMachine + "')].userKind").value("HUMAN"))
                    .andExpect(jsonPath("$.data[?(@.id=='" + personsMachine + "')].memberStatus").value("ACTIVE"))
                    .andExpect(jsonPath("$.data[?(@.id=='" + agentsMachine + "')].userKind").value("AGENT"))
                    .andExpect(jsonPath("$.data[?(@.id=='" + agentsMachine + "')].userId").value(agentId))
                    .andExpect(jsonPath("$.data[?(@.id=='" + agentsMachine + "')].userDisplayName").value("Scout"));
            mockMvc.perform(in(tenant, get("/kaya/machines/" + agentsMachine), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.userKind").value("AGENT"));
        }

        @Test
        @DisplayName("A machine whose user left the organization carries no member status in the list or on its page")
        void removedMember_hasNoMemberStatus() throws Exception {
            // Arrange: Ada registers a laptop and then leaves the organization.
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            String machineId = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");
            jdbcTemplate.update("DELETE FROM shrine.organization_members WHERE user_id = ?", ada.user().getId());

            // Act: a member opens the machine list and the laptop's page.
            ResultActions machineList = mockMvc.perform(in(tenant, get("/kaya/machines"),
                    jwtOf(tenant.member().getUser()), null));
            ResultActions machinePage = mockMvc.perform(in(tenant, get("/kaya/machines/" + machineId),
                    jwtOf(tenant.member().getUser()), null));

            // Assert: the laptop is still listed, without a member status, in both places.
            machineList.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(machineId))
                    .andExpect(jsonPath("$.data[0].memberStatus").doesNotExist());
            machinePage.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.memberStatus").doesNotExist());
        }

        @Test
        void detail_unknownOrForeignMachine_returnsNotFound() throws Exception {
            Tenant tenant = newTenant();
            Tenant foreign = newTenant();
            Person eve = signIn(foreign, "eve");
            String foreignMachine = read(createMachine(foreign, eve, "laptop"), "$.data.machine.id");

            mockMvc.perform(in(tenant, get("/kaya/machines/" + foreignMachine), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isNotFound());
            mockMvc.perform(in(tenant, get("/kaya/machines/" + UUID.randomUUID()), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    class ListingStatements {

        /**
         * The list is not paged, so it reads each machine's user, token, usage, session count and
         * membership for all machines at once, never one machine at a time.
         */
        @Test
        @DisplayName("A list of 2 and a list of 5 machines with sessions run the same number of statements")
        void listOfTwoAndListOfFive_runTheSameNumberOfStatements() throws Exception {
            // Arrange: two machines of two people, each with a session.
            Tenant tenant = newTenant();
            Person ada = signIn(tenant, "ada");
            Person bob = signIn(tenant, "bob");
            String adasMachine = read(createMachine(tenant, ada, "laptop"), "$.data.machine.id");
            String bobsMachine = read(createMachine(tenant, bob, "desktop"), "$.data.machine.id");
            recordSession(tenant, adasMachine, ada.userId());
            recordSession(tenant, bobsMachine, bob.userId());
            // The first call warms the plan caches and the connection pool, as a running server has.
            countStatementsOfListing(tenant, 2);
            long statementsForTwo = countStatementsOfListing(tenant, 2);
            for (int index = 0; index < 3; index++) {
                Person owner = bob;
                if (index % 2 == 0) {
                    owner = ada;
                }
                String machineId = read(createMachine(tenant, owner, "spare-" + index), "$.data.machine.id");
                recordSession(tenant, machineId, owner.userId());
            }

            // Act
            long statementsForFive = countStatementsOfListing(tenant, 5);

            // Assert
            assertEquals(statementsForTwo, statementsForFive, "statements for 5 vs 2 machines");
        }
    }
}
