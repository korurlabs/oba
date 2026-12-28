package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunFireClaim;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.shrine.identity.entity.User;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Proves on the real database how a run of a standing duty is claimed and ended. A duty run names no ticket, so its
 * duty takes the part the ticket has for other runs: the claim asks it whether the run is still wanted, and every end
 * of the run takes the duty's row before the run's row.
 *
 * Bigger picture:
 * A RUNNING duty run is stored directly, because the start of a duty run is refused.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
@DisplayName("Claiming and ending the runs of a standing duty")
class AgentRunDutyIT extends AbstractAgentRunIT {

    private String agentId;
    private User agent;
    private UUID organizationId;
    private UUID dutyId;

    @Autowired
    private DutyQueryService dutyQueryService;

    @BeforeEach
    void setUpDuty() throws Exception {
        agentId = fireableAgent();
        agent = userRepository.findById(UUID.fromString(agentId)).orElseThrow();
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(agentId);
    }

    @Test
    @DisplayName("Two claims at the same moment fire the queued duty run once")
    void twoClaimsAtOnce_fireTheDutyRunOnce() throws Exception {
        // Arrange: one duty run waits.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        UUID agentUserId = UUID.fromString(agentId);
        ExecutorService executor = pool(2);
        List<Optional<AgentRunFireClaim>> claims = new ArrayList<>();

        // Act: both claims wait on the agent's fire lock, which a transaction of the test holds, then run.
        try {
            Holder fireLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                    AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentId), true);
            List<Future<Optional<AgentRunFireClaim>>> pending = startAll(executor,
                    List.<Callable<Optional<AgentRunFireClaim>>>of(
                            () -> agentRunService.claimNextFire(organizationId, agentUserId),
                            () -> agentRunService.claimNextFire(organizationId, agentUserId)));
            awaitBlockedSessions(2);
            fireLock.end();
            for (Future<Optional<AgentRunFireClaim>> claim : pending) {
                claims.add(claim.get(60, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }

        // Assert: one claim got the run, which counts one fire.
        int claimsWithARun = 0;
        for (Optional<AgentRunFireClaim> claim : claims) {
            if (claim.isPresent()) {
                claimsWithARun++;
            }
        }
        assertEquals(1, claimsWithARun, "one claim fires: " + claims);
        assertNotNull(run(runId).get("fired_at"));
        assertEquals(1, run(runId).get("fire_count"));
    }

    @Test
    @DisplayName("A session that fails its duty run ends it as FAILED with its reason")
    void sessionFailsTheDutyRun_endsItAsFailed() {
        // Arrange: the duty run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);

        // Act: the session fails it.
        AgentRunResponse response = agentRunService.fail(agent, UUID.fromString(runId),
                new AgentRunFailRequest("VERIFICATION_FAILED", "The check did not pass."));

        // Assert: the run is stored as failed, with the reason and the time it ended.
        assertEquals(AgentRunState.FAILED, response.state());
        Map<String, Object> stored = run(runId);
        assertEquals("FAILED", stored.get("state"));
        assertEquals("VERIFICATION_FAILED", stored.get("failure_reason"));
        assertNotNull(stored.get("finished_at"));
    }

    @Test
    @DisplayName("A duty run finishes without a pull request")
    void finishWithoutPullRequest_succeeds() {
        // Arrange: the duty run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);

        // Act: the session finishes it and reports nothing.
        AgentRunResponse response = agentRunService.finish(agent, UUID.fromString(runId), null);

        // Assert: the run has succeeded and holds no failure reason.
        assertEquals(AgentRunState.SUCCEEDED, response.state());
        assertEquals("SUCCEEDED", run(runId).get("state"));
        assertNull(run(runId).get("failure_reason"));
    }

    @Test
    @DisplayName("A running duty run finishes although its duty was given to another agent meanwhile")
    void dutyGivenToAnotherAgentWhileRunning_runCanFinish() throws Exception {
        // Arrange: the duty is given to another agent while the run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        jdbcTemplate.update("UPDATE kaya.duties SET agent_user_id = ?::uuid WHERE id = ?", fireableAgent(), dutyId);

        // Act: the session that works on the run finishes it.
        agentRunService.finish(agent, UUID.fromString(runId), null);

        // Assert: the run has succeeded.
        assertEquals("SUCCEEDED", run(runId).get("state"));
    }

    @Test
    @DisplayName("The end of a duty run waits for a change of its duty that is being saved, before it takes the run")
    void endDuringAChangeOfTheDuty_waitsForTheChange() throws Exception {
        // Arrange: the duty run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        AtomicInteger holderPid = new AtomicInteger();
        ExecutorService executor = pool(1);

        // Act and Assert: the end of the run waits for the change, then fails the run.
        try {
            // A transaction of the test changes the duty and does not commit yet.
            Holder change = hold(executor, () -> {
                holderPid.set(backendPid());
                jdbcTemplate.update("UPDATE kaya.duties SET status = 'PAUSED'::kaya_duty_status_enum WHERE id = ?",
                        dutyId);
            }, true);
            Future<AgentRunResponse> fail = executor.submit(() -> agentRunService.fail(agent,
                    UUID.fromString(runId), new AgentRunFailRequest("VERIFICATION_FAILED", null)));
            awaitSessionBlockedBy(holderPid.get());
            // While the fail waits, nobody holds the run row, so the duty row was asked for first.
            assertEquals(1, jdbcTemplate.queryForList(
                    "SELECT id FROM kaya.agent_runs WHERE id = ?::uuid AND state = 'RUNNING' FOR UPDATE NOWAIT",
                    runId).size());
            change.end();
            assertEquals(AgentRunState.FAILED, fail.get(60, TimeUnit.SECONDS).state());
        } finally {
            executor.shutdownNow();
        }
        assertEquals("FAILED", run(runId).get("state"));
    }

    @Test
    @DisplayName("Another organization cannot lock the duty")
    void dutyLockOfAnotherOrganization_findsNothing() {
        // Arrange: a second organization.
        UUID otherOrganizationId = newTenant().organization().getId();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        // Act: each organization locks the duty.
        Boolean lockedByAnother = transaction.execute(
                (TransactionStatus status) -> dutyQueryService.lockDuty(otherOrganizationId, dutyId));
        Boolean lockedByItsOwn = transaction.execute(
                (TransactionStatus status) -> dutyQueryService.lockDuty(organizationId, dutyId));

        // Assert: only its own organization finds it.
        assertFalse(lockedByAnother);
        assertTrue(lockedByItsOwn);
    }

    @Test
    @DisplayName("A duty lock outside a transaction is refused, because nothing would hold it")
    void dutyLockWithoutATransaction_isRefused() {
        // Arrange: the organization has an active duty, and no transaction is open.

        // Act and Assert: the lock is refused.
        assertThrows(IllegalTransactionStateException.class,
                () -> dutyQueryService.lockDuty(organizationId, dutyId));
    }
}
