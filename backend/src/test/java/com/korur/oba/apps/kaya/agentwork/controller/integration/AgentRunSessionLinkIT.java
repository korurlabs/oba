package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.http.MediaType;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The link from an agent run to the session Kaya recorded of it, over HTTP. The hosted session starts its run
 * with the id the web gives the session, and the agent's machine records the same session in Kaya with that id
 * on its SessionStart event, so the run's response names Kaya's session and a person opens the transcript from
 * the run. A run whose session Kaya has not recorded names none.
 */
class AgentRunSessionLinkIT extends AbstractAgentRunIT {

    private String agentId;
    private String machineName;
    private String machineToken;

    @BeforeEach
    void setUpAgentMachine() throws Exception {
        agentId = fireableAgent();
        machineName = "cloud-" + uniqueSuffix();
        machineToken = read(mockMvc.perform(in(tenant, post("/kaya/machines"), ownerJwt(tenant),
                        "{\"machineName\":\"" + machineName + "\",\"userId\":\"" + agentId + "\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.token");
    }

    private String startedRun(String remoteSessionId) throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"),
                        "{\"sessionId\":\"" + remoteSessionId + "\"}"))
                .andExpect(status().isOk());
        return ticketId;
    }

    private void recordSession(String kayaSessionId, String remoteSessionId) throws Exception {
        String batch = "{\"sessionId\":\"" + kayaSessionId + "\","
                + "\"repository\":{\"remoteUrl\":\"git@github.com:korurlabs/link-" + uniqueSuffix() + ".git\","
                + "\"name\":\"scratch\"},"
                + "\"machine\":{\"machineName\":\"" + machineName + "\"},"
                + "\"summary\":{},"
                + "\"events\":[{\"seq\":1,\"at\":\"2026-10-20T09:00:01Z\",\"event\":\"SessionStart\","
                + "\"remote_session_id\":\"" + remoteSessionId + "\"}]}";
        mockMvc.perform(post("/kaya/ingest/batches")
                        .header("Authorization", "Bearer " + machineToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void getAgentWork_sessionRecordedInKaya_runNamesKayasSession() throws Exception {
        String remoteSessionId = "session_" + uniqueSuffix();
        String kayaSessionId = "sess-" + uniqueSuffix();
        String ticketId = startedRun(remoteSessionId);

        recordSession(kayaSessionId, remoteSessionId);

        mockMvc.perform(in(tenant, get(ticketRunsPath(ticketId)), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runs[0].kayaSessionId").value(kayaSessionId));
    }

    @Test
    void getAgentWork_sessionNotRecorded_runNamesNoKayaSession() throws Exception {
        String remoteSessionId = "session_" + uniqueSuffix();
        String ticketId = startedRun(remoteSessionId);

        recordSession("sess-" + uniqueSuffix(), "session_" + uniqueSuffix());

        mockMvc.perform(in(tenant, get(ticketRunsPath(ticketId)), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runs[0].kayaSessionId").doesNotExist());
    }
}
