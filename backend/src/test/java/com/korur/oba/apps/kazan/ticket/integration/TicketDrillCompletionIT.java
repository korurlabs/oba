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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A DRILL ticket that reaches DONE, by a person's update or by an agent's move after its merged work, records one
 * TICKET evidence on its controls and opens the next drill ticket in the board's backlog, through the real
 * application and database. The next ticket keeps the agent assignee without queuing a run for it, and the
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

    private Tenant tenant;
    private String boardId;
    private String sprintId;
    private String agentId;
    private String controlId;
    private String playbookId;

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
        doReturn(new RoutineFireResult(RoutineFireStatus.FIRED, 200, "https://claude.ai/code/session_test"))
                .when(anthropicRoutineClient).fire(eq(ROUTINE_ID), eq(SECRET), anyString());
        publishAgentWorkflows(tenant);
        controlId = read(mockMvc.perform(in(tenant, post("/kazan/compliance/controls"), ownerJwt(tenant),
                        "{\"name\":\"Backups restore " + prefix + "\",\"expected\":\"Restored\",\"weight\":5}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        playbookId = read(mockMvc.perform(in(tenant, post("/kazan/playbooks"), ownerJwt(tenant),
                        "{\"title\":\"Backup restore\",\"steps\":[{\"title\":\"Restore\",\"instructions\":"
                                + "\"Restore the latest backup.\",\"expectedOutcome\":\"Rows match.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String createDrillTicket(String ticketStatus, String assigneeId) throws Exception {
        String body = "{\"title\":\"Backup restore drill\",\"description\":\"" + DESCRIPTION + "\","
                + "\"type\":\"DRILL\",\"priority\":\"MEDIUM\",\"status\":\"" + ticketStatus + "\","
                + "\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\","
                + "\"assigneeIds\":[\"" + assigneeId + "\"],"
                + "\"drill\":{\"type\":\"BACKUP_RESTORE\",\"playbookId\":\"" + playbookId + "\",\"intervalMonths\":6},"
                + "\"controlIds\":[\"" + controlId + "\"]}";
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant), body))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private void moveAsOwner(String ticketId, String ticketStatus) throws Exception {
        mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant),
                        "{\"status\":\"" + ticketStatus + "\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    private long ticketEvidenceCollectedBy(String ticketId, String collectorId) {
        LocalDate validUntil = LocalDate.now(ZoneOffset.UTC).plusMonths(6);
        return count("SELECT count(*) FROM kazan.compliance_evidence e "
                        + "JOIN kazan.compliance_evidence_controls c ON c.evidence_id = e.id "
                        + "WHERE e.ticket_id = ?::uuid AND e.type::text = 'TICKET' AND e.collected_by_id = ?::uuid "
                        + "AND e.collected_at = ? AND e.valid_until = ? AND c.control_id = ?::uuid AND NOT e.deleted",
                ticketId, collectorId, LocalDate.now(ZoneOffset.UTC), validUntil, controlId);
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
    @DisplayName("A person's DONE records the evidence and opens the next drill ticket, which keeps the agent "
            + "without a run; a reopen and a second DONE add nothing")
    void personMovesDrillToDone_recordsEvidenceAndOpensTheNextTicket() throws Exception {
        // Arrange: a six-month drill ticket in the sprint, assigned to the agent.
        String ticketId = createDrillTicket("TODO", agentId);

        // Act: the owner closes the drill.
        moveAsOwner(ticketId, "DONE");

        // Assert: one TICKET evidence on the control, collected by the owner and valid for six months.
        assertThat(ticketEvidenceCollectedBy(ticketId, tenant.owner().getUser().getId().toString())).isEqualTo(1L);
        // Assert: one successor in the backlog, TODO, due at midnight UTC six months ahead, with the same text.
        String nextTicketId = successorOf(ticketId);
        Timestamp dueDate = jdbcTemplate.queryForObject("SELECT due_date FROM kazan.tickets WHERE id = ?::uuid",
                Timestamp.class, nextTicketId);
        assertThat(dueDate.toInstant()).isEqualTo(LocalDate.now(ZoneOffset.UTC).plusMonths(6)
                .atStartOfDay(ZoneOffset.UTC).toInstant());
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND status::text = 'TODO' "
                        + "AND type::text = 'DRILL' AND backlog_id IS NOT NULL AND sprint_id IS NULL "
                        + "AND description = ? AND drill_playbook_id = ?::uuid AND drill_interval_months = 6",
                nextTicketId, DESCRIPTION, playbookId)).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.ticket_controls WHERE ticket_id = ?::uuid "
                + "AND control_id = ?::uuid", nextTicketId, controlId)).isEqualTo(1L);
        // Assert: the agent's assignment queued a run on the first ticket, so its absence below means something.
        assertThat(count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid", ticketId))
                .isGreaterThan(0L);
        // Assert: the agent stays assigned, but no run is queued for the next ticket.
        assertThat(count("SELECT count(*) FROM kazan.ticket_assignees WHERE ticket_id = ?::uuid "
                + "AND user_id = ?::uuid AND NOT deleted", nextTicketId, agentId)).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid", nextTicketId))
                .isEqualTo(0L);

        // Act: the owner reopens the drill and closes it again.
        moveAsOwner(ticketId, "IN_PROGRESS");
        moveAsOwner(ticketId, "DONE");

        // Assert: still one evidence item and one successor.
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE ticket_id = ?::uuid", ticketId))
                .isEqualTo(1L);
        assertThat(liveSuccessors(ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An agent's DONE after its merged work records the evidence, collected by the agent, and opens the "
            + "next drill ticket")
    void agentMovesDrillToDone_recordsEvidenceAndOpensTheNextTicket() throws Exception {
        // Arrange: a drill ticket in review, worked by a person so no run is open on it.
        String ticketId = createDrillTicket("IN_REVIEW", tenant.owner().getUser().getId().toString());

        // Act: the agent's merged work moves the ticket to DONE.
        boolean moved = ticketService.moveForAgentRun(UUID.fromString(ticketId), UUID.fromString(agentId),
                Set.of(AgentTicketStage.IN_REVIEW), AgentTicketStage.DONE);

        // Assert: the ticket is DONE, the agent collected the evidence and the next drill ticket is open.
        assertThat(moved).isTrue();
        assertThat(ticketEvidenceCollectedBy(ticketId, agentId)).isEqualTo(1L);
        assertThat(liveSuccessors(ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("The database refuses a second live next ticket of the same drill ticket")
    void secondSuccessor_isRefusedByTheUniqueIndex() throws Exception {
        // Arrange: a closed drill ticket that already opened its next ticket.
        String ticketId = createDrillTicket("TODO", tenant.owner().getUser().getId().toString());
        moveAsOwner(ticketId, "DONE");

        // Act and Assert: opening another successor directly fails on the unique index, and nothing is added.
        assertThatThrownBy(() -> ticketService.openNextDrillTicket(UUID.fromString(tenant.id()),
                UUID.fromString(ticketId), LocalDate.now(ZoneOffset.UTC).plusMonths(6)
                        .atStartOfDay(ZoneOffset.UTC).toInstant()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasStackTraceContaining("tickets_drill_previous_ticket_id_uk");
        assertThat(liveSuccessors(ticketId)).isEqualTo(1L);
    }
}
