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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

/**
 * Purpose:
 * Tests over HTTP who may approve or retire a version of a fact, what is stored, and that approvals made at once are
 * handled in turn.
 *
 * Bigger picture:
 * Covers what only the real access checks, database constraints and row locks can show about a decision.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class FactDecisionIT extends AbstractAgentIT {

    private static final String APPROVE = "approve";
    private static final String RETIRE = "retire";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired private FactRepository factRepository;
    @Autowired private FactVersionRepository factVersionRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    private Tenant tenant;
    private RequestPostProcessor owner;
    private RequestPostProcessor admin;
    private RequestPostProcessor member;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        owner = ownerJwt(tenant);
        admin = jwtOf(tenant.admin().getUser());
        member = jwtOf(tenant.member().getUser());
    }

    // Every proposal has the same key, so each one is the next version of the same fact.
    private UUID aProposal(Tenant organization, RequestPostProcessor proposer) throws Exception {
        String body = JSON.writeValueAsString(Map.of("key", "SAMPLE-KEY-A", "text", "Sample text",
                "source", "Sample source", "endDate", LocalDate.now(ZoneOffset.UTC).plusDays(30).toString(),
                "visibility", "INTERNAL", "ownerUserId", ownerUserId(organization)));
        MvcResult proposal = mockMvc.perform(in(organization, post("/otak/facts"), proposer, body))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(read(proposal, "$.data.id"));
    }

    private UUID aVersionApprovedByTheOwner() throws Exception {
        UUID versionId = aProposal(tenant, member);
        decide(APPROVE, versionId, owner).andExpect(status().isOk());
        return versionId;
    }

    private String anAgentWithOtak() {
        return createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "OTAK");
    }

    private RequestPostProcessor tokenOf(String agentId) throws Exception {
        String token = issueToken(tenant, agentId);
        return (MockHttpServletRequest request) -> {
            request.addHeader("Authorization", "Bearer " + token);
            return request;
        };
    }

    private ResultActions decide(String decision, UUID versionId, RequestPostProcessor caller) throws Exception {
        return mockMvc.perform(in(tenant, post("/otak/facts/versions/" + versionId + "/" + decision), caller, null));
    }

    private FactVersion stored(UUID versionId) {
        return factVersionRepository.findById(versionId).orElseThrow();
    }

    private String wholeRow(UUID versionId) {
        return jdbcTemplate.queryForObject("SELECT to_jsonb(v)::text FROM otak.fact_versions v WHERE id = ?",
                String.class, versionId);
    }

    // Every version of the organization, as its number and status.
    private List<String> storedVersions() {
        return jdbcTemplate.queryForList("SELECT concat_ws(' ', version_number, status) FROM otak.fact_versions"
                + " WHERE organization_id = ? ORDER BY version_number", String.class, tenant.organization().getId());
    }

    @Nested
    @DisplayName("Approving a version of a fact")
    class ApproveFactVersion {

        @Test
        @DisplayName("Approving a new version retires the approved one before it, by the same person and moment")
        void approvalOfANewVersion_retiresTheOneBeforeIt() throws Exception {
            // Arrange: version 1 is approved by the owner, and version 2 is proposed.
            UUID firstId = aVersionApprovedByTheOwner();
            Instant firstApprovedAt = stored(firstId).getApprovedAt();
            UUID secondId = aProposal(tenant, member);

            // Act: an admin approves version 2.
            ResultActions answer = decide(APPROVE, secondId, admin);

            // Assert: version 2 is approved, and version 1 is retired by the admin at that moment.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(secondId.toString()))
                    .andExpect(jsonPath("$.data.status").value("APPROVED"));
            assertThat(storedVersions()).containsExactly("1 RETIRED", "2 APPROVED");
            FactVersion first = stored(firstId);
            FactVersion second = stored(secondId);
            assertThat(second.getApprovedByUserId()).isEqualTo(tenant.admin().getUser().getId());
            assertThat(first.getRetiredByUserId()).isEqualTo(tenant.admin().getUser().getId());
            assertThat(first.getRetiredAt()).isNotNull().isEqualTo(second.getApprovedAt());
            // Version 1 keeps its own approval.
            assertThat(first.getApprovedByUserId()).isEqualTo(tenant.owner().getUser().getId());
            assertThat(first.getApprovedAt()).isEqualTo(firstApprovedAt);
        }

        @Test
        @DisplayName("A first approval stores who approved the version and when, and retires nothing")
        void firstApproval_isStoredWithItsApprover() throws Exception {
            // Arrange: the only version of a fact is proposed. The database keeps microseconds.
            UUID versionId = aProposal(tenant, member);
            Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);

            // Act: an admin approves it.
            ResultActions answer = decide(APPROVE, versionId, admin);

            // Assert: the approval is stored, and no version is retired.
            answer.andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
            FactVersion version = stored(versionId);
            assertThat(version.getApprovedByUserId()).isEqualTo(tenant.admin().getUser().getId());
            assertThat(version.getApprovedAt()).isBetween(before, Instant.now());
            assertThat(version.getRetiredByUserId()).isNull();
            assertThat(version.getRetiredAt()).isNull();
            assertThat(storedVersions()).containsExactly("1 APPROVED");
        }

        @Test
        @DisplayName("Of two approvals of one version made at once, one succeeds and the other is refused")
        void twoApprovalsAtOnce_oneSucceedsAndTheOtherIsRefused() throws Exception {
            // Arrange: version 1 is approved, and version 2 is proposed.
            UUID firstId = aVersionApprovedByTheOwner();
            UUID secondId = aProposal(tenant, member);

            // Act: two approvals start while this transaction holds the fact, and go on once both wait for it.
            ExecutorService approvers = Executors.newFixedThreadPool(2);
            List<MvcResult> answers;
            try {
                TransactionTemplate holder = new TransactionTemplate(transactionManager);
                List<Future<MvcResult>> approvals = holder.execute((TransactionStatus transaction) -> {
                    factRepository.findByVersionIdAndOrganizationIdForUpdate(secondId, tenant.organization().getId())
                            .orElseThrow();
                    List<Future<MvcResult>> started = List.of(
                            approvers.submit(() -> decide(APPROVE, secondId, owner).andReturn()),
                            approvers.submit(() -> decide(APPROVE, secondId, admin).andReturn()));
                    // Reads pg_locks, because pg_stat_activity does not change within one transaction.
                    await().atMost(Duration.ofSeconds(30)).pollInSameThread().until(() ->
                            count("SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted") >= 2);
                    return started;
                });
                answers = List.of(approvals.get(0).get(60, TimeUnit.SECONDS),
                        approvals.get(1).get(60, TimeUnit.SECONDS));
            } finally {
                approvers.shutdownNow();
            }

            // Assert: one approval succeeds, and the other finds that the version is no longer proposed.
            assertThat(List.of(answers.get(0).getResponse().getStatus(), answers.get(1).getResponse().getStatus()))
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(answers.get(0).getResponse().getContentAsString() + answers.get(1).getResponse()
                    .getContentAsString()).containsOnlyOnce("OTK_STA_017");
            // Only version 2 is approved, and the approval that succeeded is the one that retired version 1.
            assertThat(storedVersions()).containsExactly("1 RETIRED", "2 APPROVED");
            FactVersion first = stored(firstId);
            FactVersion second = stored(secondId);
            assertThat(first.getRetiredByUserId()).isNotNull().isEqualTo(second.getApprovedByUserId());
            assertThat(first.getRetiredAt()).isNotNull().isEqualTo(second.getApprovedAt());
        }

        @Test
        @DisplayName("An admin may approve their own proposal")
        void adminApprovesOwnProposal_isAccepted() throws Exception {
            // Arrange: an admin proposes a version.
            UUID versionId = aProposal(tenant, admin);

            // Act: the same admin approves it.
            ResultActions answer = decide(APPROVE, versionId, admin);

            // Assert: the admin is stored as both proposer and approver.
            answer.andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
            FactVersion version = stored(versionId);
            assertThat(version.getProposedByUserId()).isEqualTo(tenant.admin().getUser().getId());
            assertThat(version.getApprovedByUserId()).isEqualTo(tenant.admin().getUser().getId());
        }

        @Test
        @DisplayName("An admin may approve a proposal of an agent they own")
        void adminApprovesProposalOfOwnAgent_isAccepted() throws Exception {
            // Arrange: an agent that the admin owns proposes a version.
            String agentId = anAgentWithOtak();
            jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ? WHERE id = ?::uuid",
                    tenant.admin().getUser().getId(), agentId);
            UUID versionId = aProposal(tenant, tokenOf(agentId));

            // Act: the admin approves it.
            ResultActions answer = decide(APPROVE, versionId, admin);

            // Assert: the agent is stored as the proposer, and the admin as the approver.
            answer.andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
            FactVersion version = stored(versionId);
            assertThat(version.getProposedByUserId()).isEqualTo(UUID.fromString(agentId));
            assertThat(version.getApprovedByUserId()).isEqualTo(tenant.admin().getUser().getId());
        }
    }

    @Nested
    @DisplayName("Retiring a version of a fact")
    class RetireFactVersion {

        @Test
        @DisplayName("A declined proposal frees its key: the next proposal is accepted with the next number")
        void declinedProposal_freesItsKeyForANewOne() throws Exception {
            // Arrange: an admin declines the open proposal.
            UUID declinedId = aProposal(tenant, member);
            decide(RETIRE, declinedId, admin).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("RETIRED"));

            // Act: a member proposes the same key again, which must be accepted.
            aProposal(tenant, member);

            // Assert: the new proposal is version 2, and the declined one was never approved.
            assertThat(storedVersions()).containsExactly("1 RETIRED", "2 PROPOSED");
            assertThat(stored(declinedId).getApprovedAt()).isNull();
            assertThat(stored(declinedId).getRetiredByUserId()).isEqualTo(tenant.admin().getUser().getId());
        }

        @Test
        @DisplayName("A retired version that was approved keeps who approved it and when")
        void retiredApprovedVersion_keepsItsApproval() throws Exception {
            // Arrange: the owner approved a version.
            UUID versionId = aVersionApprovedByTheOwner();
            Instant approvedAt = stored(versionId).getApprovedAt();

            // Act: an admin retires it.
            ResultActions answer = decide(RETIRE, versionId, admin);

            // Assert: the retirement is stored next to the approval, which did not change.
            answer.andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("RETIRED"));
            FactVersion version = stored(versionId);
            assertThat(version.getRetiredByUserId()).isEqualTo(tenant.admin().getUser().getId());
            assertThat(version.getRetiredAt()).isNotNull();
            assertThat(version.getApprovedByUserId()).isEqualTo(tenant.owner().getUser().getId());
            assertThat(version.getApprovedAt()).isNotNull().isEqualTo(approvedAt);
        }
    }

    @Nested
    @DisplayName("Refusing a decision on a version of a fact")
    class RefusedDecision {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {APPROVE, RETIRE})
        @DisplayName("A version of another organization is not found, exactly like an unknown one, and stays unchanged")
        void versionOfAnotherOrganizationOrUnknown_isNotFound(String decision) throws Exception {
            // Arrange: another organization has a proposed version.
            Tenant other = newTenant();
            UUID foreignId = aProposal(other, ownerJwt(other));
            String foreignBefore = wholeRow(foreignId);

            // Act: an admin decides on that version, and on one that does not exist.
            ResultActions foreignAnswer = decide(decision, foreignId, admin);
            ResultActions unknownAnswer = decide(decision, UUID.randomUUID(), admin);

            // Assert: both answers hold the same error, and the foreign version did not change.
            MvcResult foreign = foreignAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("OTK_NOT_014")).andReturn();
            MvcResult unknown = unknownAnswer.andExpect(status().isNotFound()).andReturn();
            assertThat(read(foreign, "$.error")).isEqualTo(read(unknown, "$.error"));
            assertThat(wholeRow(foreignId)).isEqualTo(foreignBefore);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {APPROVE, RETIRE})
        @DisplayName("A member may neither approve nor retire a version")
        void member_mayDoNeither(String decision) throws Exception {
            // Arrange: a version is proposed.
            UUID versionId = aProposal(tenant, member);
            String before = wholeRow(versionId);

            // Act: a member decides on it.
            ResultActions answer = decide(decision, versionId, member);

            // Assert: the member is refused for the role, and the version did not change.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
            assertThat(wholeRow(versionId)).isEqualTo(before);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {APPROVE, RETIRE})
        @DisplayName("An agent with Otak access is refused for its role")
        void agent_isRefusedAtTheRoleGate(String decision) throws Exception {
            // Arrange: a version is proposed, and an agent has Otak access.
            UUID versionId = aProposal(tenant, member);
            String before = wholeRow(versionId);
            RequestPostProcessor agent = tokenOf(anAgentWithOtak());

            // Act: the agent decides on the version.
            ResultActions answer = decide(decision, versionId, agent);

            // Assert: the agent is refused for the role, and the version did not change.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
            assertThat(wholeRow(versionId)).isEqualTo(before);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {APPROVE, RETIRE})
        @DisplayName("An agent is refused even when its membership holds the admin role")
        void agentHoldingAdmin_isRefusedAsAnAgent(String decision) throws Exception {
            // Arrange: a version is proposed, and an agent was made admin in the database, which no endpoint allows.
            UUID versionId = aProposal(tenant, member);
            String before = wholeRow(versionId);
            String agentId = anAgentWithOtak();
            RequestPostProcessor agent = tokenOf(agentId);
            jdbcTemplate.update("UPDATE shrine.organization_members"
                    + " SET role = 'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?::uuid", agentId);

            // Act: the agent decides on the version.
            ResultActions answer = decide(decision, versionId, agent);

            // Assert: it is refused for being an agent, and the version did not change.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("FACT_DECIDE"));
            assertThat(wholeRow(versionId)).isEqualTo(before);
        }
    }
}
