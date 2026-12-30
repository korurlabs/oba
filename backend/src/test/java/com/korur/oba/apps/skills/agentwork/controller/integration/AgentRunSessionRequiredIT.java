package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The agent session's start over HTTP while the run session setting requires the session a fire started. The
 * setting is off by default, so these tests switch it on for their own application context; a start from
 * another session while it is off is covered by {@link AgentRunControllerIT}. The base class answers every fire
 * without a session id unless a test names one.
 */
@TestPropertySource(properties = "oba.skills.agent-runs.require-run-session=true")
class AgentRunSessionRequiredIT extends AbstractAgentRunIT {

    private static String startBody(String sessionId) {
        return "{\"sessionId\":\"" + sessionId + "\"}";
    }

    /** Another session than the fired one gets 409 SKL_AGW_044 and the run stays QUEUED for the fired session. */
    @Test
    void startRun_anotherSessionThanTheFiredOne_answers409AndOnlyTheFiredSessionStartsIt() throws Exception {
        String agentId = fireableAgent();
        String machineToken = issueMachineToken(agentId);
        doReturn(new RoutineFireResult(RoutineFireStatus.FIRED, 200, "session_01Fired", SESSION_URL))
                .when(anthropicRoutineClient).fire(anyString(), anyString(), anyString());
        String firedRunId = runIdOf(createTicket(agentId), agentId);
        awaitFired(firedRunId);

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + firedRunId + "/start"), startBody("cse_01Plan")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_044"));
        assertEquals("QUEUED", run(firedRunId).get("state"));

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + firedRunId + "/start"), startBody("cse_01Fired")))
                .andExpect(status().isOk());
        assertEquals("cse_01Fired", run(firedRunId).get("session_id"));
    }

    /**
     * A routine agent's run whose fire answered without a session id gets 409 SKL_AGW_044 for any session and
     * stays QUEUED without a session, so a session that read its id from next cannot take it first.
     */
    @Test
    @DisplayName("Once required, a routine agent's run no fire named a session for is refused with SKL_AGW_044 and "
            + "stays QUEUED")
    void startRun_runNoFireNamedASessionFor_answers409AndStaysQueued() throws Exception {
        // Arrange: a routine agent's run whose fire answered without a session id.
        String agentId = fireableAgent();
        String machineToken = issueMachineToken(agentId);
        String firedRunId = runIdOf(createTicket(agentId), agentId);
        awaitFired(firedRunId);

        // Act and assert: any session's start is refused with 409.
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + firedRunId + "/start"), startBody("cse_01Plan")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_044"));
        // Assert: the run stays QUEUED without a session.
        assertEquals("QUEUED", run(firedRunId).get("state"));
        assertNull(run(firedRunId).get("session_id"));
    }
}
