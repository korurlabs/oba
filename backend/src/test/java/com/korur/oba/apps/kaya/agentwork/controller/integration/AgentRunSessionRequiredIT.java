package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The agent session's start over HTTP while the run session setting requires the session a fire started. The
 * setting is off by default, so these tests switch it on for their own application context; a start from
 * another session while it is off is covered by {@link AgentRunControllerIT}.
 */
@TestPropertySource(properties = "oba.kaya.agent-runs.require-run-session=true")
class AgentRunSessionRequiredIT extends AbstractAgentRunIT {

    private static String startBody(String sessionId) {
        return "{\"sessionId\":\"" + sessionId + "\"}";
    }

    /** Another session than the fired one gets 409 KAY_AGW_044 and the run stays QUEUED for the fired session. */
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
                .andExpect(jsonPath("$.error.code").value("KAY_AGW_044"));
        assertEquals("QUEUED", run(firedRunId).get("state"));

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + firedRunId + "/start"), startBody("cse_01Fired")))
                .andExpect(status().isOk());
        assertEquals("cse_01Fired", run(firedRunId).get("session_id"));
    }
}
