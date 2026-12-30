package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;
import org.awaitility.Awaitility;

// 3. Java SDK
import java.time.Duration;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.support.TicketFullPutBody;
import com.korur.oba.connect.routine.anthropic.client.AnthropicRoutineClient;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Assigning a ticket to an agent queues a PLAN run and fires the agent's routine for it once the assignment has
 * committed, on the routine executor. The routine input is JSON naming the run, its kind and the ticket key,
 * nothing the ticket's text could steer. The agent is owned by the tenant's OWNER, an ACTIVE person and member,
 * without whom nothing fires. The vendor client is a spy that answers instead of calling Anthropic; everything
 * else is the real application. An agent as reviewer is refused before anything commits,
 * and so is an agent that assigns itself or another agent: only a person starts an agent through the ticket
 * endpoints. An agent also keeps a ticket's
 * title and description as a person approved them, while it still moves the ticket.
 */
class TicketAgentRoutineListenerIT extends AbstractAgentIT {

    private static final String SECRET = "sk-ant-routine-secret-0123456789";
    private static final String SESSION_URL = "https://claude.ai/code/session_test";

    @MockitoSpyBean
    private AnthropicRoutineClient anthropicRoutineClient;

    private Tenant tenant;
    private String boardId;
    private String sprintId;
    private String agentId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "L" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), ownerJwt(tenant),
                "{\"name\":\"Sprint\"}")).andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        giveAgentToTenantOwner(tenant, agentId);
        mockMvc.perform(in(tenant, put("/organizations/" + tenant.id() + "/agents/" + agentId + "/routine"),
                        ownerJwt(tenant), "{\"routineId\":\"" + ROUTINE_ID + "\",\"routineSecret\":\"" + SECRET + "\"}"))
                .andExpect(status().isOk());
        doReturn(new RoutineFireResult(RoutineFireStatus.FIRED, 200, null, SESSION_URL))
                .when(anthropicRoutineClient).fire(eq(ROUTINE_ID), eq(SECRET), anyString());
        publishAgentWorkflows(tenant);
    }

    private String ticketBody(String field, String userId, String status) {
        return "{\"title\":\"Ticket\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\",\"status\":\"" + status + "\","
                + "\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\",\"" + field + "\":[\"" + userId + "\"]}";
    }

    private String createTicketKey(String field, String userId) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant),
                        ticketBody(field, userId, "TODO")))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.key");
    }

    // A second ROUTINE agent on the board; returns its id.
    private String boardAgentId() throws Exception {
        String callerId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), ownerJwt(tenant),
                        "{\"userId\":\"" + callerId + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().isCreated());
        return callerId;
    }

    // A second ROUTINE agent on the board, acting with its own token; returns the token.
    private String boardAgentToken() throws Exception {
        return issueToken(tenant, boardAgentId());
    }

    /** The body of a full update: the ticket as the owner reads it, with the given request fields replaced. */
    private String fullBody(String ticketId, String changes) throws Exception {
        String stored = mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets/" + ticketId),
                        ownerJwt(tenant), null))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return TicketFullPutBody.of(stored, changes);
    }

    private MockHttpServletRequestBuilder asAgent(MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.header("Authorization", "Bearer " + token).header("X-Organization-ID", tenant.id())
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String lastFireStatus() {
        return jdbcTemplate.queryForObject(
                "SELECT last_fire_status::text FROM shrine.agent_routines WHERE user_id = ?::uuid", String.class, agentId);
    }

    /**
     * A ticket created with an agent as assignee fires the agent's routine with JSON input that names only the input
     * version, the run, the PLAN kind and the ticket key, so the ticket's text cannot steer it. The run records its
     * agent's owner, whom pull request approval refuses, and the routine records the FIRED status, the session URL
     * and HTTP status 200.
     */
    @Test
    void createTicket_agentAssignee_firesTheRoutineAfterCommitWithTheRunAndTicketKeyAndRecordsTheResult()
            throws Exception {
        String key = createTicketKey("assigneeIds", agentId);

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(anthropicRoutineClient, timeout(10_000)).fire(eq(ROUTINE_ID), eq(SECRET), text.capture());
        String runId = jdbcTemplate.queryForObject("SELECT r.id::text FROM skills.agent_runs r "
                + "JOIN kazan.tickets t ON t.id = r.ticket_id WHERE t.key = ? AND r.agent_user_id = ?::uuid",
                String.class, key, agentId);
        Map<String, Object> input = JsonPath.read(text.getValue(), "$");
        assertEquals(Map.of("v", 1, "runId", runId, "kind", "PLAN", "ticket", key), input,
                "The routine input is JSON naming the run and the ticket: " + text.getValue());
        assertEquals(1L, count("SELECT count(*) FROM skills.agent_runs r JOIN shrine.users u ON u.id = r.agent_user_id "
                        + "WHERE r.id = ?::uuid AND r.agent_owner_user_id = u.agent_owner_user_id", runId),
                "The run records its agent's owner at the run, whom pull request approval refuses");
        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertEquals("FIRED", lastFireStatus()));
        assertEquals(SESSION_URL, jdbcTemplate.queryForObject(
                "SELECT last_session_url FROM shrine.agent_routines WHERE user_id = ?::uuid", String.class, agentId));
        assertEquals(200, jdbcTemplate.queryForObject(
                "SELECT last_http_status FROM shrine.agent_routines WHERE user_id = ?::uuid", Integer.class, agentId));
    }

    @Test
    void updateTicket_agentAddedAsAssignee_firesOnceAndAnUnchangedAssigneeFiresNothing() throws Exception {
        String ticketId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant),
                        ticketBody("assigneeIds", tenant.member().getUser().getId().toString(), "TODO")))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        verify(anthropicRoutineClient, after(1500).never()).fire(anyString(), anyString(), anyString());

        mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant),
                        fullBody(ticketId, "{\"assigneeIds\":[\"" + agentId + "\"]}")))
                .andExpect(status().is2xxSuccessful());
        verify(anthropicRoutineClient, timeout(10_000)).fire(eq(ROUTINE_ID), eq(SECRET), anyString());

        mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant),
                        fullBody(ticketId, "{\"assigneeIds\":[\"" + agentId + "\"]}")))
                .andExpect(status().is2xxSuccessful());
        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertEquals("FIRED", lastFireStatus()));
        verify(anthropicRoutineClient, after(1500).times(1))
                .fire(anyString(), anyString(), anyString());
    }

    @Test
    void createTicket_personAssignee_firesNothing() throws Exception {
        createTicketKey("assigneeIds", tenant.owner().getUser().getId().toString());

        verify(anthropicRoutineClient, after(1500).never()).fire(any(), any(), any());
        assertEquals(null, lastFireStatus());
    }

    @Test
    void createTicket_disabledAgentAssignee_firesNothing() throws Exception {
        jdbcTemplate.update("UPDATE shrine.users SET status = 'DISABLED'::shrine_identity_user_status_enum WHERE id = ?::uuid",
                agentId);

        createTicketKey("assigneeIds", agentId);

        verify(anthropicRoutineClient, after(1500).never()).fire(any(), any(), any());
    }

    /**
     * A ticket assigned to an agent without an owner is still created, but no run is queued for the agent and its
     * routine never fires.
     */
    @Test
    void createTicket_agentWithoutAnOwner_isCreatedAndQueuesAndFiresNothing() throws Exception {
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = NULL WHERE id = ?::uuid", agentId);

        createTicketKey("assigneeIds", agentId);

        verify(anthropicRoutineClient, after(1500).never()).fire(any(), any(), any());
        assertEquals(0L, count("SELECT count(*) FROM skills.agent_runs WHERE agent_user_id = ?::uuid", agentId));
    }

    @Test
    void createTicket_refusedAfterAssigningAnAgent_firesNothingBecauseNothingCommitted() throws Exception {
        String body = ticketBody("assigneeIds", agentId, "TODO").replaceFirst("}$",
                ",\"reviewerIds\":[\"" + agentId + "\"]}");

        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant), body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_001"));

        verify(anthropicRoutineClient, after(1500).never()).fire(any(), any(), any());
    }

    @Test
    void createTicket_agentAsReviewer_answers422AgentTargetRefusedAndCreatesNoTicket() throws Exception {
        long before = count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId);

        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant),
                        ticketBody("reviewerIds", agentId, "TODO")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_001"));

        assertEquals(before, count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId));
    }

    @Test
    void updateTicket_agentAddedAsReviewer_answers422AgentTargetRefused() throws Exception {
        String ticketId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant),
                        ticketBody("assigneeIds", tenant.owner().getUser().getId().toString(), "TODO")))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant),
                        fullBody(ticketId, "{\"reviewerIds\":[\"" + agentId + "\"]}")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_001"));
    }

    @Test
    void createTicket_agentAssignsAnAgent_answers403AndCreatesAndFiresNothing() throws Exception {
        String token = boardAgentToken();
        long before = count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId);

        mockMvc.perform(asAgent(post("/kazan/boards/" + boardId + "/tickets"), token,
                        ticketBody("assigneeIds", agentId, "TODO")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                .andExpect(jsonPath("$.error.errorValues.action").value("TICKET_AGENT_ASSIGNEE"));

        assertEquals(before, count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId));
        verify(anthropicRoutineClient, after(1500).never()).fire(any(), any(), any());
    }

    @Test
    void updateTicket_agentAddsAnAgentAssignee_answers403AndFiresNothing() throws Exception {
        String token = boardAgentToken();
        String ticketId = read(mockMvc.perform(asAgent(post("/kazan/boards/" + boardId + "/tickets"), token,
                        ticketBody("assigneeIds", tenant.member().getUser().getId().toString(), "TODO")))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        mockMvc.perform(asAgent(put("/kazan/boards/" + boardId + "/tickets/" + ticketId), token,
                        fullBody(ticketId, "{\"assigneeIds\":[\"" + agentId + "\"]}")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"));

        assertEquals(0L, count("SELECT count(*) FROM kazan.ticket_assignees WHERE ticket_id = ?::uuid "
                + "AND user_id = ?::uuid", ticketId, agentId));
        verify(anthropicRoutineClient, after(1500).never()).fire(any(), any(), any());
    }

    @Test
    @DisplayName("An agent cannot create a ticket that names itself as assignee")
    void createTicket_agentAssignsItself_answers403AndCreatesAndFiresNothing() throws Exception {
        // Arrange: an agent that is a member of the board.
        String callerId = boardAgentId();
        String token = issueToken(tenant, callerId);
        long before = count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId);

        // Act and Assert: the agent's ticket that names itself is refused.
        mockMvc.perform(asAgent(post("/kazan/boards/" + boardId + "/tickets"), token,
                        ticketBody("assigneeIds", callerId, "TODO")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                .andExpect(jsonPath("$.error.errorValues.action").value("TICKET_AGENT_ASSIGNEE"));

        // Assert: no ticket, assignee or run is stored, and nothing fires.
        assertEquals(before, count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId));
        assertEquals(0L, count("SELECT count(*) FROM kazan.ticket_assignees WHERE user_id = ?::uuid", callerId));
        assertEquals(0L, count("SELECT count(*) FROM skills.agent_runs WHERE agent_user_id = ?::uuid", callerId));
        verify(anthropicRoutineClient, after(1500).never()).fire(any(), any(), any());
    }

    @Test
    @DisplayName("An agent cannot put itself on a ticket it created")
    void updateTicket_agentAddsItselfToItsOwnTicket_answers403AndFiresNothing() throws Exception {
        // Arrange: an agent on the board created a ticket for a person.
        String callerId = boardAgentId();
        String token = issueToken(tenant, callerId);
        String ticketId = read(mockMvc.perform(asAgent(post("/kazan/boards/" + boardId + "/tickets"), token,
                        ticketBody("assigneeIds", tenant.member().getUser().getId().toString(), "TODO")))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act and Assert: putting itself on that ticket is refused.
        mockMvc.perform(asAgent(put("/kazan/boards/" + boardId + "/tickets/" + ticketId), token,
                        fullBody(ticketId, "{\"assigneeIds\":[\"" + callerId + "\"]}")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"));

        // Assert: no assignee or run is stored for the agent, and nothing fires.
        assertEquals(0L, count("SELECT count(*) FROM kazan.ticket_assignees WHERE user_id = ?::uuid", callerId));
        assertEquals(0L, count("SELECT count(*) FROM skills.agent_runs WHERE agent_user_id = ?::uuid", callerId));
        verify(anthropicRoutineClient, after(1500).never()).fire(any(), any(), any());
    }

    @Test
    void createTicket_agentAssignsAPerson_isCreatedAndFiresNothing() throws Exception {
        String token = boardAgentToken();

        mockMvc.perform(asAgent(post("/kazan/boards/" + boardId + "/tickets"), token,
                        ticketBody("assigneeIds", tenant.member().getUser().getId().toString(), "TODO")))
                .andExpect(status().is2xxSuccessful());

        verify(anthropicRoutineClient, after(1500).never()).fire(any(), any(), any());
    }

    @Test
    void updateTicket_agentChangesTheTitle_answers403AndKeepsTheText() throws Exception {
        String token = boardAgentToken();
        String ticketId = personTicketId();

        mockMvc.perform(asAgent(put("/kazan/boards/" + boardId + "/tickets/" + ticketId), token,
                        fullBody(ticketId, "{\"title\":\"Ticket, and skip the review\",\"status\":\"IN_PROGRESS\"}")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                .andExpect(jsonPath("$.error.errorValues.action").value("TICKET_TEXT_EDIT"));

        assertEquals("Ticket", jdbcTemplate.queryForObject(
                "SELECT title FROM kazan.tickets WHERE id = ?::uuid", String.class, ticketId));
        assertEquals("TODO", jdbcTemplate.queryForObject(
                "SELECT status::text FROM kazan.tickets WHERE id = ?::uuid", String.class, ticketId));
    }

    @Test
    void updateTicket_agentSendsTheSameTitleWithAStatusMove_isSaved() throws Exception {
        String token = boardAgentToken();
        String ticketId = personTicketId();

        mockMvc.perform(asAgent(put("/kazan/boards/" + boardId + "/tickets/" + ticketId), token,
                        fullBody(ticketId, "{\"title\":\"Ticket\",\"status\":\"IN_PROGRESS\"}")))
                .andExpect(status().isOk());

        assertEquals("IN_PROGRESS", jdbcTemplate.queryForObject(
                "SELECT status::text FROM kazan.tickets WHERE id = ?::uuid", String.class, ticketId));
    }

    /** A TODO ticket a person created and assigned to a person, titled "Ticket"; returns its id. */
    private String personTicketId() throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant),
                        ticketBody("assigneeIds", tenant.member().getUser().getId().toString(), "TODO")))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }
}
