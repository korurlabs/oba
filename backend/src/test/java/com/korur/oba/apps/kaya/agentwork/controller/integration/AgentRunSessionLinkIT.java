package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.http.MediaType;

// 2. Third-party
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Duration;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The link from an agent run to the session Kaya recorded of it, over HTTP. The hosted session starts its run
 * with the id the web gives the session, and the agent's machine records the same session in Kaya with that id
 * on its SessionStart event, so the run's response names Kaya's session and a person opens the transcript from
 * the run. A run whose session Kaya has not recorded names none.
 *
 * The recorded session of a running run also names the run's ticket, which Kaya links once, and the run waits
 * while that session waits for its user: the main session stopped, nobody answered, and it did not end.
 */
class AgentRunSessionLinkIT extends AbstractAgentRunIT {

    private static final String START = "{\"seq\":1,\"at\":\"2026-10-20T09:00:01Z\",\"event\":\"SessionStart\","
            + "\"remote_session_id\":\"%s\"}";
    private static final String PROMPT = "{\"seq\":%d,\"at\":\"2026-10-20T09:00:02Z\",\"event\":\"UserPromptSubmit\","
            + "\"prompt\":\"Go on\"}";
    private static final String MAIN_TOOL = "{\"seq\":%d,\"at\":\"2026-10-20T09:00:03Z\",\"event\":\"PreToolUse\","
            + "\"tool_name\":\"Bash\",\"tool_use_id\":\"toolu_%d\",\"command\":\"ls\"}";
    private static final String MAIN_STOP = "{\"seq\":%d,\"at\":\"2026-10-20T09:00:04Z\",\"event\":\"Stop\","
            + "\"last_assistant_message\":\"Which file?\"}";
    private static final String SUBAGENT_TOOL = "{\"seq\":%d,\"at\":\"2026-10-20T09:00:05Z\",\"event\":\"PreToolUse\","
            + "\"agent_id\":\"a1\",\"tool_name\":\"Read\",\"tool_use_id\":\"toolu_%d\"}";
    private static final String END = "{\"seq\":%d,\"at\":\"2026-10-20T09:00:06Z\",\"event\":\"SessionEnd\"}";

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
        start(ticketId, remoteSessionId);
        return ticketId;
    }

    private void start(String ticketId, String remoteSessionId) throws Exception {
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"),
                        "{\"sessionId\":\"" + remoteSessionId + "\"}"))
                .andExpect(status().isOk());
    }

    private String repositoryUrl() {
        return "git@github.com:korurlabs/link-" + uniqueSuffix() + ".git";
    }

    private void recordSession(String kayaSessionId, String remoteSessionId) throws Exception {
        recordBatch(kayaSessionId, repositoryUrl(), START.formatted(remoteSessionId));
    }

    /** Sends one batch of the session's events as the agent's machine; every batch names the session's repository. */
    private void recordBatch(String kayaSessionId, String remoteUrl, String... events) throws Exception {
        String batch = "{\"sessionId\":\"" + kayaSessionId + "\","
                + "\"repository\":{\"remoteUrl\":\"" + remoteUrl + "\",\"name\":\"scratch\"},"
                + "\"machine\":{\"machineName\":\"" + machineName + "\"},"
                + "\"summary\":{},"
                + "\"events\":[" + String.join(",", events) + "]}";
        mockMvc.perform(post("/kaya/ingest/batches")
                        .header("Authorization", "Bearer " + machineToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch))
                .andExpect(status().is2xxSuccessful());
    }

    private String ticketKey(String ticketId) {
        return jdbcTemplate.queryForObject("SELECT ticket_key FROM kaya.agent_tickets WHERE ticket_id = ?::uuid",
                String.class, ticketId);
    }

    private long agentRunLinks(String kayaSessionId) {
        return count("SELECT count(*) FROM kaya.session_links l JOIN kaya.sessions s ON s.id = l.session_id "
                + "WHERE s.session_id = ? AND l.source = 'AGENT_RUN'", kayaSessionId);
    }

    private void awaitAgentRunLink(String kayaSessionId) {
        Awaitility.await().atMost(Duration.ofSeconds(15))
                .untilAsserted(() -> assertEquals(1L, agentRunLinks(kayaSessionId),
                        "the run's ticket is linked to session " + kayaSessionId));
    }

    private void assertWaiting(String ticketId, boolean waiting) throws Exception {
        mockMvc.perform(in(tenant, get(ticketRunsPath(ticketId)), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runs[0].waiting").value(waiting));
        mockMvc.perform(in(tenant, get("/kaya/runs"), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].waiting").value(waiting));
    }

    /**
     * A run started with a remote session id, whose session the agent's machine then records in Kaya with that id on
     * its SessionStart event, names Kaya's session id in the ticket's run list and in the organization's run list, so a
     * person opens the transcript from the run.
     */
    @Test
    void getAgentWork_sessionRecordedInKaya_runNamesKayasSession() throws Exception {
        String remoteSessionId = "session_" + uniqueSuffix();
        String kayaSessionId = "sess-" + uniqueSuffix();
        String ticketId = startedRun(remoteSessionId);

        recordSession(kayaSessionId, remoteSessionId);

        mockMvc.perform(in(tenant, get(ticketRunsPath(ticketId)), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runs[0].kayaSessionId").value(kayaSessionId));
        mockMvc.perform(in(tenant, get("/kaya/runs"), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].kayaSessionId").value(kayaSessionId));
    }

    /**
     * A run whose remote session Kaya has not recorded names no Kaya session in the ticket's run list, even when Kaya
     * recorded another session with another remote id.
     */
    @Test
    void getAgentWork_sessionNotRecorded_runNamesNoKayaSession() throws Exception {
        String remoteSessionId = "session_" + uniqueSuffix();
        String ticketId = startedRun(remoteSessionId);

        recordSession("sess-" + uniqueSuffix(), "session_" + uniqueSuffix());

        mockMvc.perform(in(tenant, get(ticketRunsPath(ticketId)), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runs[0].kayaSessionId").doesNotExist());
    }

    /**
     * The first batch of the session a running run started links the session to the run's ticket, as a KAZAN_TICKET
     * link with the ticket's key and the source AGENT_RUN, and a later batch of the same session adds no second link.
     */
    @Test
    void ingest_sessionOfARunningRun_linksTheRunsTicketOnce() throws Exception {
        String remoteSessionId = "session_" + uniqueSuffix();
        String kayaSessionId = "sess-" + uniqueSuffix();
        String remoteUrl = repositoryUrl();
        String ticketId = startedRun(remoteSessionId);

        recordBatch(kayaSessionId, remoteUrl, START.formatted(remoteSessionId));
        awaitAgentRunLink(kayaSessionId);
        recordBatch(kayaSessionId, remoteUrl, PROMPT.formatted(2));

        Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5))
                .until(() -> agentRunLinks(kayaSessionId) == 1L);
        mockMvc.perform(in(tenant, get("/kaya/sessions/" + kayaSessionId), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.links.length()").value(1))
                .andExpect(jsonPath("$.data.links[0].kind").value("KAZAN_TICKET"))
                .andExpect(jsonPath("$.data.links[0].reference").value(ticketKey(ticketId)))
                .andExpect(jsonPath("$.data.links[0].source").value("AGENT_RUN"));
    }

    /**
     * A batch recorded before the run started with its session links nothing, also once the run has started, and the
     * link to the run's ticket appears with the session's next batch.
     */
    @Test
    void ingest_batchBeforeTheStart_linksNothingUntilTheNextBatch() throws Exception {
        String remoteSessionId = "session_" + uniqueSuffix();
        String kayaSessionId = "sess-" + uniqueSuffix();
        String remoteUrl = repositoryUrl();
        String ticketId = createTicket(agentId);

        recordBatch(kayaSessionId, remoteUrl, START.formatted(remoteSessionId));
        start(ticketId, remoteSessionId);
        assertEquals(0L, agentRunLinks(kayaSessionId));
        recordBatch(kayaSessionId, remoteUrl, MAIN_TOOL.formatted(2, 2));

        awaitAgentRunLink(kayaSessionId);
    }

    /**
     * A run whose main session stopped after a prompt and did not end reads as waiting in both run lists, also when a
     * subagent used a tool after the stop, and no longer reads as waiting once the owner cancels the run.
     */
    @Test
    void waiting_mainSessionStoppedAndNotEnded_runWaitsUntilItIsCancelled() throws Exception {
        String remoteSessionId = "session_" + uniqueSuffix();
        String ticketId = startedRun(remoteSessionId);

        // A subagent's tool call after the main session stopped does not answer the person's question.
        recordBatch("sess-" + uniqueSuffix(), repositoryUrl(), START.formatted(remoteSessionId), PROMPT.formatted(2),
                MAIN_STOP.formatted(3), SUBAGENT_TOOL.formatted(4, 4));

        assertWaiting(ticketId, true);
        String runId = runIdOf(ticketId, agentId);
        mockMvc.perform(in(tenant, post(ticketRunsPath(ticketId) + "/" + runId + "/cancel"), ownerJwt(tenant), null))
                .andExpect(status().isOk());
        assertWaiting(ticketId, false);
    }

    /**
     * A run whose main session used a tool again after its stop does not read as waiting, because the session went on
     * working.
     */
    @Test
    void waiting_mainSessionBusyAgainAfterItsStop_runDoesNotWait() throws Exception {
        String remoteSessionId = "session_" + uniqueSuffix();
        String ticketId = startedRun(remoteSessionId);

        recordBatch("sess-" + uniqueSuffix(), repositoryUrl(), START.formatted(remoteSessionId), PROMPT.formatted(2),
                MAIN_STOP.formatted(3), MAIN_TOOL.formatted(4, 4));

        assertWaiting(ticketId, false);
    }

    /**
     * A run whose session ended after its stop does not read as waiting: only a session that stopped and did not end
     * waits for its user.
     */
    @Test
    void waiting_sessionEndedAfterItsStop_runDoesNotWait() throws Exception {
        String remoteSessionId = "session_" + uniqueSuffix();
        String ticketId = startedRun(remoteSessionId);

        recordBatch("sess-" + uniqueSuffix(), repositoryUrl(), START.formatted(remoteSessionId), PROMPT.formatted(2),
                MAIN_STOP.formatted(3), END.formatted(4));

        assertWaiting(ticketId, false);
    }
}
