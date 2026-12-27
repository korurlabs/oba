package com.korur.oba.apps.otak.fact.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

/**
 * Purpose:
 * Tests over HTTP who may propose a fact, what is stored, and that proposals made at once are handled in turn.
 *
 * Bigger picture:
 * Covers what only the real access checks, database constraints and row locks can show about a proposal.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class FactProposalIT extends AbstractAgentIT {

    private static final String KEY = "SAMPLE-KEY-A";
    // The outer spaces show that a text is stored as sent.
    private static final String TEXT = " Sample text ";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired private FactRepository factRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    private Tenant tenant;
    private LocalDate endDate;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        endDate = LocalDate.now(ZoneOffset.UTC).plusDays(30);
    }

    private String aProposal(String text, String ownerUserId) {
        return JSON.writeValueAsString(Map.of("key", KEY, "text", text, "source", "Sample source",
                "endDate", endDate.toString(), "visibility", "INTERNAL", "ownerUserId", ownerUserId));
    }

    private ResultActions propose(Tenant organization, RequestPostProcessor caller, String body) throws Exception {
        return mockMvc.perform(in(organization, post("/otak/facts"), caller, body));
    }

    private ResultActions proposeAsMember(Tenant organization) throws Exception {
        return propose(organization, jwtOf(organization.member().getUser()),
                aProposal(TEXT, ownerUserId(organization)));
    }

    private UUID anApprovedFact() throws Exception {
        MvcResult proposal = proposeAsMember(tenant).andExpect(status().isCreated()).andReturn();
        UUID versionId = UUID.fromString(read(proposal, "$.data.id"));
        jdbcTemplate.update("UPDATE otak.fact_versions SET status = 'APPROVED', approved_at = now(),"
                + " approved_by_user_id = ?::uuid WHERE id = ?", ownerUserId(tenant), versionId);
        return versionId;
    }

    private String wholeRow(UUID versionId) {
        return jdbcTemplate.queryForObject("SELECT to_jsonb(v)::text FROM otak.fact_versions v WHERE id = ?",
                String.class, versionId);
    }

    // Every version of the organization, as the counter of its fact, its own number and its status.
    private List<String> storedVersions(Tenant organization) {
        return jdbcTemplate.queryForList("""
                SELECT concat_ws(' ', f.latest_version_number, v.version_number, v.status)
                FROM otak.facts f JOIN otak.fact_versions v ON v.fact_id = f.id
                WHERE f.organization_id = ? ORDER BY v.version_number
                """, String.class, organization.organization().getId());
    }

    private long storedFacts(Tenant organization) {
        return count("SELECT count(*) FROM otak.facts WHERE organization_id = ?", organization.organization().getId());
    }

    @Nested
    @DisplayName("Proposing a fact")
    class ProposeFact {

        @Test
        @DisplayName("The first proposal of a key is stored as sent, as version 1 of a new fact")
        void firstProposal_isStoredAsVersionOne() throws Exception {
            // Act: a member proposes a fact whose key is new.
            ResultActions answer = proposeAsMember(tenant);

            // Assert: the answer holds the proposed version.
            MvcResult created = answer.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.key").value(KEY))
                    .andExpect(jsonPath("$.data.versionNumber").value(1))
                    .andExpect(jsonPath("$.data.text").value(TEXT))
                    .andExpect(jsonPath("$.data.source").value("Sample source"))
                    .andExpect(jsonPath("$.data.endDate").value(endDate.toString()))
                    .andExpect(jsonPath("$.data.visibility").value("INTERNAL"))
                    .andExpect(jsonPath("$.data.status").value("PROPOSED"))
                    .andExpect(jsonPath("$.data.createdAt").isNotEmpty()).andReturn();
            // The database holds the same, with its owner and proposer.
            assertThat(storedVersions(tenant)).containsExactly("1 1 PROPOSED");
            assertThat(jdbcTemplate.queryForMap("SELECT text, source, end_date::text, visibility::text,"
                    + " owner_user_id, proposed_by_user_id FROM otak.fact_versions WHERE id = ?::uuid",
                    read(created, "$.data.id"))).isEqualTo(Map.of("text", TEXT, "source", "Sample source",
                    "end_date", endDate.toString(), "visibility", "INTERNAL",
                    "owner_user_id", tenant.owner().getUser().getId(),
                    "proposed_by_user_id", tenant.member().getUser().getId()));
        }

        @Test
        @DisplayName("The same key in another organization is a separate fact")
        void sameKeyInAnotherOrganization_makesASeparateFact() throws Exception {
            // Arrange: one organization has an approved fact with the key.
            Tenant other = newTenant();
            anApprovedFact();

            // Act: a member of another organization proposes the same key.
            ResultActions answer = proposeAsMember(other);

            // Assert: the other organization starts at version 1, and the first fact is unchanged.
            answer.andExpect(status().isCreated()).andExpect(jsonPath("$.data.versionNumber").value(1));
            assertThat(storedVersions(other)).containsExactly("1 1 PROPOSED");
            assertThat(storedVersions(tenant)).containsExactly("1 1 APPROVED");
        }

        @Test
        @DisplayName("A new version of an approved fact is proposed next to it, and the approved version stays as it was")
        void newVersionOfApprovedFact_isProposedAndLeavesTheApprovedRowUnchanged() throws Exception {
            // Arrange: an approved fact, with its whole row.
            UUID approvedId = anApprovedFact();
            String approvedBefore = wholeRow(approvedId);

            // Act: a member proposes a new version.
            ResultActions answer = proposeAsMember(tenant);

            // Assert: version 2 waits for a decision, and no column of version 1 changed.
            answer.andExpect(status().isCreated()).andExpect(jsonPath("$.data.versionNumber").value(2));
            assertThat(storedVersions(tenant)).containsExactly("2 1 APPROVED", "2 2 PROPOSED");
            assertThat(wholeRow(approvedId)).isEqualTo(approvedBefore);
        }

        @Test
        @DisplayName("A fact with an open proposal accepts no second one")
        void openProposal_refusesAnother() throws Exception {
            // Arrange: a proposal waits for a decision.
            proposeAsMember(tenant).andExpect(status().isCreated());

            // Act: a member proposes the same fact again.
            ResultActions answer = proposeAsMember(tenant);

            // Assert: it is refused, and only the first version exists.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("OTK_STA_016"));
            assertThat(storedVersions(tenant)).containsExactly("1 1 PROPOSED");
        }

        @Test
        @DisplayName("An agent with its own Otak grant may propose, and is recorded as the proposer")
        void agentWithOtak_mayPropose() throws Exception {
            // Arrange: an agent with Otak access and a token, which only a routine agent can get.
            String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "OTAK");
            String token = issueToken(tenant, agentId);
            RequestPostProcessor agent = (MockHttpServletRequest request) -> {
                request.addHeader("Authorization", "Bearer " + token);
                return request;
            };

            // Act: the agent proposes a fact that a person owns.
            ResultActions answer = propose(tenant, agent, aProposal(TEXT, ownerUserId(tenant)));

            // Assert: the version is stored with the agent as its proposer.
            answer.andExpect(status().isCreated());
            assertThat(count("SELECT count(*) FROM otak.fact_versions WHERE organization_id = ?"
                    + " AND proposed_by_user_id = ?::uuid", tenant.organization().getId(), agentId)).isEqualTo(1);
        }

        @Test
        @DisplayName("A member without Otak access may not propose")
        void memberWithoutOtak_isRefused() throws Exception {
            // Arrange: an organization that granted no app to anyone.
            Tenant withoutGrants = newTenantWithoutGrants();

            // Act: its member proposes a fact.
            ResultActions answer = proposeAsMember(withoutGrants);

            // Assert: the member is refused and nothing is stored.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
            assertThat(storedFacts(withoutGrants)).isZero();
        }

        @Test
        @DisplayName("An agent cannot own a fact, even as an active member with Otak access")
        void agentAsOwner_isRefused() throws Exception {
            // Arrange: an agent that is an active member with Otak access.
            String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "OTAK");

            // Act: a member names the agent as the owner.
            ResultActions answer = propose(tenant, jwtOf(tenant.member().getUser()), aProposal(TEXT, agentId));

            // Assert: the owner is refused and nothing is stored.
            answer.andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("OTK_VAL_022"));
            assertThat(storedFacts(tenant)).isZero();
        }

        @Test
        @DisplayName("A text with a NUL character, which the database cannot store, is refused as invalid input")
        void textWithNul_isRefusedAsInvalid() throws Exception {
            // Act: a member proposes a text that holds a NUL.
            ResultActions answer = propose(tenant, jwtOf(tenant.member().getUser()),
                    aProposal("Sample\u0000text", ownerUserId(tenant)));

            // Assert: the request is refused as invalid, not as a server error.
            answer.andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertThat(storedFacts(tenant)).isZero();
        }

        @ParameterizedTest(name = "the fact is already approved: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("Of two proposals made at once, one is stored with the next number and the other is refused")
        void twoProposalsAtOnce_oneIsStoredAndTheOtherIsRefused(boolean approvedFact) throws Exception {
            // Arrange: the key is new, or its fact has an approved version.
            List<String> expectedVersions = List.of("1 1 PROPOSED");
            if (approvedFact) {
                anApprovedFact();
                expectedVersions = List.of("2 1 APPROVED", "2 2 PROPOSED");
            }

            // Act: two proposals start while this transaction holds the fact, and go on once both wait for it.
            ExecutorService proposers = Executors.newFixedThreadPool(2);
            List<MvcResult> answers;
            try {
                TransactionTemplate holder = new TransactionTemplate(transactionManager);
                List<Future<MvcResult>> proposals = holder.execute((TransactionStatus transaction) -> {
                    factRepository.insertIfAbsent(tenant.organization().getId(), KEY);
                    factRepository.findByOrganizationIdAndKeyForUpdate(tenant.organization().getId(), KEY).orElseThrow();
                    List<Future<MvcResult>> started = List.of(
                            proposers.submit(() -> proposeAsMember(tenant).andReturn()),
                            proposers.submit(() -> proposeAsMember(tenant).andReturn()));
                    // Reads pg_locks, because pg_stat_activity does not change within one transaction.
                    await().atMost(Duration.ofSeconds(30)).pollInSameThread().until(() ->
                            count("SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted") >= 2);
                    return started;
                });
                answers = List.of(proposals.get(0).get(60, TimeUnit.SECONDS), proposals.get(1).get(60, TimeUnit.SECONDS));
            } finally {
                proposers.shutdownNow();
            }

            // Assert: one is created, the other meets the open proposal, and the next number is used once.
            assertThat(List.of(answers.get(0).getResponse().getStatus(), answers.get(1).getResponse().getStatus()))
                    .containsExactlyInAnyOrder(201, 409);
            assertThat(answers.get(0).getResponse().getContentAsString() + answers.get(1).getResponse()
                    .getContentAsString()).containsOnlyOnce("OTK_STA_016");
            assertThat(storedVersions(tenant)).isEqualTo(expectedVersions);
        }
    }
}
