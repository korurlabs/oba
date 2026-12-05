package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

// 3. Java SDK
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.shrine.identity.entity.User;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * A session's fail of a run on the real database, racing a person's change of the run's ticket. A fail
 * ends the run and then moves the ticket back and comments on it, while a move to DONE takes the ticket
 * row and then cancels the ticket's runs. The fail takes the ticket row before it ends the run, so the two
 * never hold a row the other waits for.
 */
class AgentRunFailIT extends AbstractAgentRunIT {

    private static final String REASON = "VERIFICATION_FAILED";
    private static final String DETAIL = "mvn verify still fails after three fix attempts";

    private String ticketId;
    private String runId;
    private User agent;

    @BeforeEach
    void setUpRunningRun() throws Exception {
        String agentId = fireableAgent();
        ticketId = createTicket(agentId);
        runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        agent = userRepository.findById(UUID.fromString(agentId)).orElseThrow();
        agentRunService.start(agent, UUID.fromString(runId), "session-fails", null, null);
    }

    /**
     * A transaction of the test holds the ticket row until the session's fail and the person's move of the
     * ticket to DONE both wait on it. Whichever goes first, the other waits for its commit: a fail that
     * goes first ends the run FAILED and the move then finds no open run; a move that goes first cancels
     * the run and the fail is refused with 409 KAY_AGW_019. A deadlock would end one of them with a lock
     * failure instead, which the person sees as 500.
     */
    @Test
    void fail_whileAPersonMovesItsTicketToDone_bothFinishWithoutADeadlock() throws Exception {
        awaitFireRoundsDone();
        ExecutorService executor = pool(2);
        Object failOutcome;
        MvcResult update;
        try {
            Holder ticketRow = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM kazan.tickets WHERE id = ?::uuid FOR UPDATE", ticketId), false);
            Future<AgentRunResponse> fail = executor.submit(() -> agentRunService.fail(agent,
                    UUID.fromString(runId), new AgentRunFailRequest(REASON, DETAIL)));
            Future<MvcResult> moveToDone = executor.submit(() -> updateTicket(ticketId, "{\"status\":\"DONE\"}"));
            awaitBlockedSessions(2);
            ticketRow.end();
            failOutcome = outcomeOf(fail);
            update = moveToDone.get(60, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertEquals(200, update.getResponse().getStatus(), update.getResponse().getContentAsString());
        assertEquals("DONE", ticketStatus(ticketId));
        if (failOutcome instanceof ConflictException refused) {
            assertEquals("KAY_AGW_019", refused.getErrorCode(), "a fail after the move finds the run ended");
            assertEquals("CANCELLED", run(runId).get("state"));
        } else {
            assertEquals(AgentRunState.FAILED, assertInstanceOf(AgentRunResponse.class, failOutcome).state());
            assertEquals("FAILED", run(runId).get("state"));
        }
    }

    /** The answer a fail returned, or the refusal it threw. */
    private static Object outcomeOf(Future<AgentRunResponse> fail) throws Exception {
        try {
            return fail.get(60, TimeUnit.SECONDS);
        } catch (ExecutionException failure) {
            return assertInstanceOf(ConflictException.class, failure.getCause());
        }
    }
}
