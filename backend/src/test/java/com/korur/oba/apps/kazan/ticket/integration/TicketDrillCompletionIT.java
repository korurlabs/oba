package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.service.TicketDrillService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.connect.routine.anthropic.client.AnthropicRoutineClient;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A DRILL ticket that reaches DONE, by a person's update or by an agent's move after its merged work, opens the
 * next drill ticket in the board's backlog and records no compliance evidence, through the real application and
 * database. The next ticket keeps the agent assignee without queuing a run for it, and the
 * database lets one live ticket at most follow a drill ticket. The vendor client is a spy that answers instead of
 * calling Anthropic.
 */
class TicketDrillCompletionIT extends AbstractAgentIT {

    private static final String SECRET = "sk-ant-routine-secret-0123456789";
    private static final String DESCRIPTION = "Restore the latest backup to a scratch database and count the rows.";

    @MockitoSpyBean
    private AnthropicRoutineClient anthropicRoutineClient;

    @Autowired
    private TicketService ticketService;

    @Autowired
    private TicketDrillService ticketDrillService;

    private Tenant tenant;
    private String boardId;
    private String sprintId;
    private String agentId;
    private String controlId;
    private String runbookId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "D" + uniqueSuffix().substring(0, 8).toUpperCase();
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
        doReturn(new RoutineFireResult(RoutineFireStatus.FIRED, 200, null, "https://claude.ai/code/session_test"))
                .when(anthropicRoutineClient).fire(eq(ROUTINE_ID), eq(SECRET), anyString());
        publishAgentWorkflows(tenant);
        controlId = read(mockMvc.perform(in(tenant, post("/kazan/compliance/controls"), ownerJwt(tenant),
                        "{\"name\":\"Backups restore " + prefix + "\",\"expected\":\"Restored\",\"weight\":5}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        runbookId = read(mockMvc.perform(in(tenant, post("/kazan/runbooks"), ownerJwt(tenant),
                        "{\"title\":\"Backup restore\","
                        + "\"controlIds\":[],\"assetIds\":[],\"steps\":[{\"title\":\"Restore\",\"instructions\":"
                                + "\"Restore the latest backup.\",\"expectedOutcome\":\"Rows match.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String createDrillTicket(String ticketStatus, String assigneeId) throws Exception {
        return createTicketWithDrill(ticketStatus, assigneeId,
                "{\"type\":\"PROCEDURE_TEST\",\"runbookId\":\"" + runbookId + "\",\"intervalMonths\":6,"
                        + "\"scenario\":\"Backup lost\",\"successCriteria\":\"Rows match\",\"outcome\":\"PASSED\"}");
    }

    private String createTicketWithDrill(String ticketStatus, String assigneeId, String drill) throws Exception {
        String body = "{\"title\":\"Backup restore drill\",\"description\":\"" + DESCRIPTION + "\","
                + "\"type\":\"DRILL\",\"priority\":\"MEDIUM\",\"status\":\"" + ticketStatus + "\","
                + "\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\","
                + "\"assigneeIds\":[\"" + assigneeId + "\"],"
                + "\"drill\":" + drill + ","
                + "\"controlId\":\"" + controlId + "\"}";
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant), body))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private void moveAsOwner(String ticketId, String ticketStatus) throws Exception {
        mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId + "/status"),
                        ownerJwt(tenant), "{\"status\":\"" + ticketStatus + "\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    private long evidenceCiting(String ticketId) {
        return count("SELECT count(*) FROM kazan.compliance_evidence WHERE ticket_id = ?::uuid", ticketId);
    }

    private long liveSuccessors(String ticketId) {
        return count("SELECT count(*) FROM kazan.tickets WHERE drill_previous_ticket_id = ?::uuid AND NOT deleted",
                ticketId);
    }

    private String successorOf(String ticketId) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM kazan.tickets "
                + "WHERE drill_previous_ticket_id = ?::uuid AND NOT deleted", String.class, ticketId);
    }

    @Test
    @DisplayName("A person's DONE opens the next drill ticket, which keeps the agent without a run, and records no "
            + "evidence; a reopen and a second DONE add nothing")
    void personMovesDrillToDone_opensTheNextTicketWithoutEvidence() throws Exception {
        // Arrange: a six-month drill ticket in the sprint, assigned to the agent.
        String ticketId = createDrillTicket("TODO", agentId);

        // Act: the owner closes the drill.
        moveAsOwner(ticketId, "DONE");

        // Assert: no evidence cites the drill ticket; a person records drill evidence by hand.
        assertThat(evidenceCiting(ticketId)).isZero();
        // Assert: one successor in the backlog, TODO, due at midnight UTC six months ahead, with the same text.
        String nextTicketId = successorOf(ticketId);
        Timestamp dueDate = jdbcTemplate.queryForObject("SELECT due_date FROM kazan.tickets WHERE id = ?::uuid",
                Timestamp.class, nextTicketId);
        assertThat(dueDate.toInstant()).isEqualTo(LocalDate.now(ZoneOffset.UTC).plusMonths(6)
                .atStartOfDay(ZoneOffset.UTC).toInstant());
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND status::text = 'TODO' "
                        + "AND type::text = 'DRILL' AND backlog_id IS NOT NULL AND sprint_id IS NULL "
                        + "AND description = ? AND drill_runbook_id = ?::uuid AND drill_interval_months = 6 "
                        + "AND drill_type::text = 'PROCEDURE_TEST' AND control_id = ?::uuid "
                        + "AND drill_scenario = 'Backup lost' AND drill_success_criteria = 'Rows match' "
                        + "AND drill_outcome IS NULL",
                nextTicketId, DESCRIPTION, runbookId, controlId)).isEqualTo(1L);
        // Assert: the agent's assignment queued a run on the first ticket, so its absence below means something.
        assertThat(count("SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?::uuid", ticketId))
                .isGreaterThan(0L);
        // Assert: the agent stays assigned, but no run is queued for the next ticket.
        assertThat(count("SELECT count(*) FROM kazan.ticket_assignees WHERE ticket_id = ?::uuid "
                + "AND user_id = ?::uuid AND NOT deleted", nextTicketId, agentId)).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?::uuid", nextTicketId))
                .isEqualTo(0L);

        // Act: the owner reopens the drill and closes it again.
        moveAsOwner(ticketId, "IN_PROGRESS");
        moveAsOwner(ticketId, "DONE");

        // Assert: still no evidence and one successor.
        assertThat(evidenceCiting(ticketId)).isZero();
        assertThat(liveSuccessors(ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An agent's DONE after its merged work opens the next drill ticket and records no evidence")
    void agentMovesDrillToDone_opensTheNextTicketWithoutEvidence() throws Exception {
        // Arrange: a drill ticket in review, worked by a person so no run is open on it.
        String ticketId = createDrillTicket("IN_REVIEW", tenant.owner().getUser().getId().toString());

        // Act: the agent's merged work moves the ticket to DONE.
        boolean moved = ticketService.moveForAgentRun(UUID.fromString(ticketId), UUID.fromString(agentId),
                Set.of(AgentTicketStage.IN_REVIEW), AgentTicketStage.DONE);

        // Assert: the ticket is DONE, no evidence cites it and the next drill ticket is open.
        assertThat(moved).isTrue();
        assertThat(evidenceCiting(ticketId)).isZero();
        assertThat(liveSuccessors(ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A drill without an outcome is not set to DONE, by a person or by an agent's merged work, and opens "
            + "no next ticket")
    void drillWithoutOutcome_staysOpen() throws Exception {
        // Arrange: a drill ticket in review that nobody judged yet.
        String ticketId = createTicketWithDrill("IN_REVIEW", tenant.owner().getUser().getId().toString(),
                "{\"type\":\"PROCEDURE_TEST\",\"runbookId\":\"" + runbookId + "\",\"intervalMonths\":6}");

        // Act and Assert: the owner's close is refused with the reason.
        mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId + "/status"),
                        ownerJwt(tenant), "{\"status\":\"DONE\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_120"));

        // Act: the agent's merged work asks for DONE.
        boolean moved = ticketService.moveForAgentRun(UUID.fromString(ticketId), UUID.fromString(agentId),
                Set.of(AgentTicketStage.IN_REVIEW), AgentTicketStage.DONE);

        // Assert: the ticket is still in review and no next ticket opened.
        assertThat(moved).isFalse();
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND status::text = 'IN_REVIEW'",
                ticketId)).isEqualTo(1L);
        assertThat(liveSuccessors(ticketId)).isZero();
    }

    @Test
    @DisplayName("The database refuses a second live next ticket of the same drill ticket")
    void secondSuccessor_isRefusedByTheUniqueIndex() throws Exception {
        // Arrange: a closed drill ticket that already opened its next ticket.
        String ticketId = createDrillTicket("TODO", tenant.owner().getUser().getId().toString());
        moveAsOwner(ticketId, "DONE");

        // Act and Assert: opening another successor directly fails on the unique index, and nothing is added.
        assertThatThrownBy(() -> ticketDrillService.openNextDrillTicket(UUID.fromString(tenant.id()),
                UUID.fromString(ticketId), LocalDate.now(ZoneOffset.UTC).plusMonths(6)
                        .atStartOfDay(ZoneOffset.UTC).toInstant()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasStackTraceContaining("tickets_drill_previous_ticket_id_uk");
        assertThat(liveSuccessors(ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A chaos experiment's next ticket keeps the control and the five experiment fields, without a runbook")
    void chaosExperimentDone_opensTheNextTicketWithTheExperiment() throws Exception {
        // Arrange: a chaos experiment on the control, worked by a person.
        String ticketId = createTicketWithDrill("TODO", tenant.owner().getUser().getId().toString(),
                "{\"type\":\"CHAOS_EXPERIMENT\",\"intervalMonths\":3,\"hypothesis\":\"Checkout stays up\","
                        + "\"scope\":\"API pods in staging\",\"allowedFaults\":\"Kill one pod\","
                        + "\"abortConditions\":\"Error rate above 5%\",\"rollback\":\"Scale back to three pods\","
                        + "\"outcome\":\"FAILED\"}");

        // Act: the owner closes the experiment.
        moveAsOwner(ticketId, "DONE");

        // Assert: the next ticket repeats the experiment on the same control and names no runbook.
        String nextTicketId = successorOf(ticketId);
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid "
                        + "AND drill_type::text = 'CHAOS_EXPERIMENT' AND drill_runbook_id IS NULL "
                        + "AND drill_interval_months = 3 AND control_id = ?::uuid "
                        + "AND drill_hypothesis = 'Checkout stays up' AND drill_scope = 'API pods in staging' "
                        + "AND drill_allowed_faults = 'Kill one pod' AND drill_abort_conditions = 'Error rate above 5%' "
                        + "AND drill_rollback = 'Scale back to three pods'",
                nextTicketId, controlId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A response exercise's next ticket keeps the playbook and names no runbook")
    void responseExerciseDone_opensTheNextTicketWithThePlaybook() throws Exception {
        // Arrange: a response exercise on a playbook, worked by a person.
        String playbookId = read(mockMvc.perform(in(tenant, post("/kazan/playbooks"), ownerJwt(tenant),
                        "{\"title\":\"Ransomware\",\"controlIds\":[],\"runbookIds\":[\"" + runbookId + "\"]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        String ticketId = createTicketWithDrill("TODO", tenant.owner().getUser().getId().toString(),
                "{\"type\":\"RESPONSE_EXERCISE\",\"playbookId\":\"" + playbookId + "\",\"intervalMonths\":12,"
                        + "\"outcome\":\"PARTIALLY_PASSED\"}");

        // Act
        moveAsOwner(ticketId, "DONE");

        // Assert
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid "
                        + "AND drill_type::text = 'RESPONSE_EXERCISE' AND drill_playbook_id = ?::uuid "
                        + "AND drill_runbook_id IS NULL AND drill_interval_months = 12",
                successorOf(ticketId), playbookId)).isEqualTo(1L);
    }
}
