package com.korur.oba.apps.kaya.dutyaction.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.duty.service.DutyService;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionVerdictService;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Proves on PostgreSQL who may give a verdict on a proposed duty action, what is stored of it, and that an action gets
 * one verdict at most and none after its duty was stopped or its time ran out.
 *
 * Bigger picture:
 * A verdict waits for the lock on the duty before it reads the duty and looks for an earlier verdict. Only real
 * transactions can prove that two verdicts, or a stop and a verdict, run one after the other. Proposals are stored by
 * plain SQL, so a test does not depend on the proposing of an action.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@DisplayName("Giving a verdict on a proposed duty action on PostgreSQL")
class DutyActionVerdictServiceIT extends AbstractAgentRunIT {

    @Autowired
    private DutyActionVerdictService dutyActionVerdictService;

    @Autowired
    private DutyService dutyService;

    @Autowired
    private AgentReviewProperties agentReviewProperties;

    private UUID configuredAgentUserId;
    private String proposingAgentId;
    private String reviewerAgentId;
    private User reviewer;
    private UUID organizationId;
    private UUID dutyId;

    @BeforeEach
    void setUpReviewerAndDuty() throws Exception {
        // The setting is shared by every test of the application, so it is kept to be put back.
        configuredAgentUserId = agentReviewProperties.getAgentUserId();
        proposingAgentId = fireableAgent();
        reviewerAgentId = fireableAgent();
        reviewer = agentUser(reviewerAgentId);
        agentReviewProperties.setAgentUserId(reviewer.getId());
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(proposingAgentId);
    }

    @AfterEach
    void restoreReviewer() {
        agentReviewProperties.setAgentUserId(configuredAgentUserId);
    }

    // The stored user of an agent, as a caller of the service.
    private User agentUser(String agentId) {
        return userRepository.findById(UUID.fromString(agentId)).orElseThrow();
    }

    // A stored proposal that a running run of the given agent made for the duty.
    private UUID aProposalOfARunOf(String runAgentId) {
        UUID runId = UUID.fromString(insertDutyRun(dutyId, runAgentId, AgentRunState.RUNNING));
        return DutyActionProposalFixture.insertProposal(jdbcTemplate,
                DutyActionProposalFixture.sampleColumns(organizationId, dutyId, runId));
    }

    // The configured reviewer approves the proposal.
    private DutyActionVerdict approve(UUID proposalId) {
        return dutyActionVerdictService.giveVerdict(reviewer, proposalId, DutyActionDecision.APPROVED,
                DutyActionVerdictFixture.REASON);
    }

    // Every column of every stored verdict on the proposal as one text each, so any changed value shows.
    private List<String> verdictRows(UUID proposalId) {
        return jdbcTemplate.queryForList("SELECT v::text FROM kaya.duty_action_verdicts v WHERE v.proposal_id = ?",
                String.class, proposalId);
    }

    @Nested
    @DisplayName("Giving a verdict on a proposed action")
    class GiveVerdict {

        @ParameterizedTest(name = "{0}")
        @EnumSource(DutyActionDecision.class)
        @DisplayName("AC1, AC2: An approval and a refusal are stored with the proposal, its organization, the "
                + "reviewer, the reason and a time")
        void decisionOfTheReviewer_isStored(DutyActionDecision decision) {
            // Arrange: a run of the duty proposed an action.
            UUID proposalId = aProposalOfARunOf(proposingAgentId);

            // Act: the reviewer gives its verdict.
            DutyActionVerdict givenVerdict = dutyActionVerdictService.giveVerdict(reviewer, proposalId, decision,
                    DutyActionVerdictFixture.REASON);

            // Assert: the one stored row holds what was judged, by whom, how and why, and when.
            Map<String, Object> row = jdbcTemplate.queryForMap("""
                    SELECT id, proposal_id, organization_id, reviewer_agent_user_id, reason,
                           decision::text AS decision, created_at
                    FROM kaya.duty_action_verdicts WHERE proposal_id = ?
                    """, proposalId);
            assertThat(row)
                    .containsEntry("id", givenVerdict.getId())
                    .containsEntry("proposal_id", proposalId)
                    .containsEntry("organization_id", organizationId)
                    .containsEntry("reviewer_agent_user_id", reviewer.getId())
                    .containsEntry("reason", DutyActionVerdictFixture.REASON)
                    .containsEntry("decision", decision.name());
            assertThat(row.get("created_at")).isNotNull();
            assertThat(givenVerdict.getCreatedAt()).isNotNull();
        }

        @Test
        @DisplayName("AC3: A second verdict is refused, and the first one stays as it was")
        void secondVerdict_isRefusedAndTheFirstStays() {
            // Arrange: the reviewer approved the action.
            UUID proposalId = aProposalOfARunOf(proposingAgentId);
            approve(proposalId);
            List<String> rowsBefore = verdictRows(proposalId);

            // Act and Assert: a refusal of the same action is refused.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId,
                    DutyActionDecision.REFUSED, "Another sample reason"))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_024"));

            // Assert: there is still the one row, with every column as it was.
            assertThat(verdictRows(proposalId)).hasSize(1).isEqualTo(rowsBefore);
        }

        @Test
        @DisplayName("AC4: Of two verdicts given at the same moment, one is stored and the other is refused")
        void twoVerdictsAtOnce_storeOne() throws Exception {
            // Arrange: a proposed action that nobody judged yet.
            UUID proposalId = aProposalOfARunOf(proposingAgentId);
            AtomicInteger holderPid = new AtomicInteger();
            ExecutorService executor = pool(2);
            List<DutyActionVerdict> storedVerdicts = new ArrayList<>();
            List<Throwable> refusals = new ArrayList<>();

            // Act: both verdicts wait for the duty, whose row a transaction of the test holds, then run.
            try {
                Holder dutyLock = hold(executor, () -> {
                    holderPid.set(backendPid());
                    jdbcTemplate.queryForList("SELECT id FROM kaya.duties WHERE id = ? FOR UPDATE", dutyId);
                }, true);
                Callable<DutyActionVerdict> verdict = () -> approve(proposalId);
                List<Future<DutyActionVerdict>> verdicts = startAll(executor, List.of(verdict, verdict));
                // One verdict waits for the test's transaction, and the other one waits behind it.
                int firstWaitingPid = awaitSessionBlockedBy(holderPid.get());
                awaitSessionBlockedBy(firstWaitingPid);
                dutyLock.end();
                for (Future<DutyActionVerdict> pendingVerdict : verdicts) {
                    try {
                        storedVerdicts.add(pendingVerdict.get(60, TimeUnit.SECONDS));
                    } catch (ExecutionException failure) {
                        refusals.add(failure.getCause());
                    }
                }
            } finally {
                executor.shutdownNow();
            }

            // Assert
            // One verdict was stored, and the other was told that the action is already judged.
            assertThat(storedVerdicts).hasSize(1);
            assertThat(refusals).singleElement()
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_024"));
            // The action has one row.
            assertThat(verdictRows(proposalId)).hasSize(1);
        }

        @Test
        @DisplayName("AC5: A stop of the duty that lands while a verdict waits wins, and nothing is stored")
        void stopWhileTheVerdictWaits_refusesTheVerdict() throws Exception {
            // Arrange: a proposed action of an active duty, and the admin who will stop the duty.
            UUID proposalId = aProposalOfARunOf(proposingAgentId);
            User admin = tenant.admin().getUser();
            AtomicInteger holderPid = new AtomicInteger();
            ExecutorService executor = pool(1);

            // Act and Assert: the verdict waits for the stop, then is refused.
            try {
                // The stop has done its work and is not committed yet.
                Holder stop = hold(executor, () -> {
                    holderPid.set(backendPid());
                    dutyService.stopDuty(admin, organizationId, dutyId);
                }, true);
                Future<DutyActionVerdict> verdict = executor.submit(() -> approve(proposalId));
                awaitSessionBlockedBy(holderPid.get());
                stop.end();
                assertThatThrownBy(() -> verdict.get(60, TimeUnit.SECONDS))
                        .isInstanceOfSatisfying(ExecutionException.class, (ExecutionException failure) ->
                                assertThat(failure.getCause()).isInstanceOfSatisfying(ConflictException.class,
                                        (ConflictException refusal) ->
                                                assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_023")));
            } finally {
                executor.shutdownNow();
            }

            // Assert: the duty is stopped, and nothing was stored.
            assertThat(jdbcTemplate.queryForObject("SELECT status::text FROM kaya.duties WHERE id = ?", String.class,
                    dutyId)).isEqualTo("STOPPED");
            assertThat(verdictRows(proposalId)).isEmpty();
        }

        @Test
        @DisplayName("AC6: A proposal of another organization is not found")
        void proposalOfAnotherOrganization_isNotFound() {
            // Arrange: a second organization has an active duty, a run of it and a proposal of that run.
            Tenant otherTenant = newTenant();
            UUID otherOrganizationId = otherTenant.organization().getId();
            UUID proposingAgentUserId = UUID.fromString(proposingAgentId);
            UUID foreignDutyId = aDutyOfAnotherOrganization(otherTenant, proposingAgentUserId);
            UUID foreignRunId = aRunningDutyRun(otherOrganizationId, foreignDutyId, proposingAgentUserId);
            UUID proposalId = DutyActionProposalFixture.insertProposal(jdbcTemplate,
                    DutyActionProposalFixture.sampleColumns(otherOrganizationId, foreignDutyId, foreignRunId));

            // Act and Assert: for the reviewer the proposal does not exist.
            assertThatThrownBy(() -> approve(proposalId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_026"));

            // Assert: nothing was stored.
            assertThat(verdictRows(proposalId)).isEmpty();
        }

        @Test
        @DisplayName("AC7: A verdict on an expired proposal is refused")
        void expiredProposal_isRefused() {
            // Arrange: the action was proposed 13 hours ago and nobody judged it.
            UUID proposalId = aProposalOfARunOf(proposingAgentId);
            jdbcTemplate.update("UPDATE kaya.duty_action_proposals SET created_at = created_at - interval '13 hours' "
                    + "WHERE id = ?", proposalId);

            // Act and Assert: the verdict comes too late.
            assertThatThrownBy(() -> approve(proposalId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_025"));

            // Assert: nothing was stored.
            assertThat(verdictRows(proposalId)).isEmpty();
        }

        @Test
        @DisplayName("An agent that is not the configured reviewer cannot give a verdict")
        void anotherAgent_isForbidden() throws Exception {
            // Arrange: a proposed action, and an agent of the organization that neither proposed it nor reviews.
            UUID proposalId = aProposalOfARunOf(proposingAgentId);
            User otherAgent = agentUser(fireableAgent());

            // Act and Assert: that agent is refused.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(otherAgent, proposalId,
                    DutyActionDecision.APPROVED, DutyActionVerdictFixture.REASON))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("KAY_AGW_045"));

            // Assert: nothing was stored.
            assertThat(verdictRows(proposalId)).isEmpty();
        }

        @Test
        @DisplayName("The reviewer cannot judge an action that its own run proposed, even when the duty belongs to "
                + "another agent")
        void reviewerAsAgentOfTheRun_isForbidden() {
            // Arrange: a run of the reviewer proposed the action, and the duty belongs to the other agent.
            UUID proposalId = aProposalOfARunOf(reviewerAgentId);

            // Act and Assert: the reviewer is refused.
            assertThatThrownBy(() -> approve(proposalId))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_022"));

            // Assert: nothing was stored.
            assertThat(verdictRows(proposalId)).isEmpty();
        }
    }
}
