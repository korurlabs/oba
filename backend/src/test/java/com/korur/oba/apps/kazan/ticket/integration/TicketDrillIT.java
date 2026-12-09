package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 4. Internal
import com.korur.oba.connect.routine.anthropic.client.AnthropicRoutineClient;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

/**
 * Drill tickets over HTTP on the real application and database: a procedure test and a chaos experiment created and
 * read back with their control, the per-type field rules, the full replacement an update makes of the drill details,
 * the tenant check on a runbook of another organization, and the PLAN run that assigning an agent queues like on any
 * other ticket.
 */
class TicketDrillIT extends AbstractAgentIT {

    private static final String SECRET = "sk-ant-routine-secret-0123456789";

    private static final String CHAOS_DRILL = "{\"type\":\"CHAOS_EXPERIMENT\",\"intervalMonths\":3,"
            + "\"hypothesis\":\"Checkout stays up\",\"scope\":\"API pods in staging\","
            + "\"allowedFaults\":\"Kill one pod\",\"abortConditions\":\"Error rate above 5%\","
            + "\"rollback\":\"Scale back to three pods\"}";

    @MockitoSpyBean
    private AnthropicRoutineClient anthropicRoutineClient;

    private Tenant tenant;
    private String boardId;
    private String sprintId;
    private String runbookId;
    private String controlId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "R" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), ownerJwt(tenant),
                "{\"name\":\"Sprint\"}")).andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        runbookId = createRunbook(tenant);
        controlId = createControl(tenant);
    }

    private String createRunbook(Tenant owner) throws Exception {
        return read(mockMvc.perform(in(owner, post("/kazan/runbooks"), ownerJwt(owner),
                        "{\"title\":\"Backup restore\",\"steps\":[{\"title\":\"Restore\",\"instructions\":"
                                + "\"Restore the latest backup.\",\"expectedOutcome\":\"Rows match.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String createControl(Tenant owner) throws Exception {
        return read(mockMvc.perform(in(owner, post("/kazan/compliance/controls"), ownerJwt(owner),
                        "{\"name\":\"Backups restore " + uniqueSuffix() + "\",\"expected\":\"Restored\","
                                + "\"weight\":5}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static String procedureTest(String runbook) {
        return "{\"type\":\"PROCEDURE_TEST\",\"runbookId\":\"" + runbook + "\",\"intervalMonths\":6}";
    }

    private String drillBody(String drill, String assigneeIds) {
        return "{\"title\":\"Backup restore drill\",\"description\":\"Restore it.\",\"type\":\"DRILL\","
                + "\"priority\":\"MEDIUM\",\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId
                + "\",\"assigneeIds\":[" + assigneeIds + "],\"drill\":" + drill + ",\"controlId\":\"" + controlId
                + "\"}";
    }

    private ResultActions postDrill(String body) throws Exception {
        return mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant), body));
    }

    private ResultActions getTicket(String ticketId) throws Exception {
        return mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant),
                null));
    }

    private long ticketsOnBoard() {
        return count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId);
    }

    @Test
    @DisplayName("A procedure test is created and read back with its runbook and control")
    void createAndGetProcedureTest_returnsRunbookAndControl() throws Exception {
        // Arrange and Act: the owner creates the drill ticket.
        String ticketId = read(postDrill(drillBody(procedureTest(runbookId), ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Assert: the detail returns the type, the drill details and the control.
        getTicket(ticketId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("DRILL"))
                .andExpect(jsonPath("$.data.drill.type").value("PROCEDURE_TEST"))
                .andExpect(jsonPath("$.data.drill.runbookId").value(runbookId))
                .andExpect(jsonPath("$.data.drill.intervalMonths").value(6))
                .andExpect(jsonPath("$.data.drill.hypothesis").doesNotExist())
                .andExpect(jsonPath("$.data.control.id").value(controlId))
                .andExpect(jsonPath("$.data.risks").doesNotExist())
                .andExpect(jsonPath("$.data.controls").doesNotExist());
    }

    @Test
    @DisplayName("A chaos experiment is created and read back with its five fields and no runbook")
    void createAndGetChaosExperiment_returnsTheExperiment() throws Exception {
        // Arrange and Act
        String ticketId = read(postDrill(drillBody(CHAOS_DRILL, ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Assert
        getTicket(ticketId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.drill.type").value("CHAOS_EXPERIMENT"))
                .andExpect(jsonPath("$.data.drill.runbookId").doesNotExist())
                .andExpect(jsonPath("$.data.drill.hypothesis").value("Checkout stays up"))
                .andExpect(jsonPath("$.data.drill.scope").value("API pods in staging"))
                .andExpect(jsonPath("$.data.drill.allowedFaults").value("Kill one pod"))
                .andExpect(jsonPath("$.data.drill.abortConditions").value("Error rate above 5%"))
                .andExpect(jsonPath("$.data.drill.rollback").value("Scale back to three pods"))
                .andExpect(jsonPath("$.data.control.id").value(controlId));
    }

    @Test
    @DisplayName("A DRILL ticket without drill details is refused with KAZ_VAL_084 and creates no ticket")
    void createDrillTicket_noDrillDetails_answers422() throws Exception {
        // Act and Assert: drill details without a type are refused earlier, by the request's bean validation.
        postDrill(drillBody("null", ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_084"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A procedure test without a runbook is refused with KAZ_VAL_093 naming runbookId")
    void createProcedureTest_noRunbook_answers422() throws Exception {
        // Act and Assert
        postDrill(drillBody("{\"type\":\"PROCEDURE_TEST\"}", ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_093"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A procedure test with an experiment field is refused with KAZ_VAL_094")
    void createProcedureTest_experimentField_answers422() throws Exception {
        // Act and Assert
        postDrill(drillBody("{\"type\":\"PROCEDURE_TEST\",\"runbookId\":\"" + runbookId
                + "\",\"hypothesis\":\"Holds\"}", ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_094"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A chaos experiment missing fields is refused with KAZ_VAL_093")
    void createChaosExperiment_missingFields_answers422() throws Exception {
        // Act and Assert
        postDrill(drillBody("{\"type\":\"CHAOS_EXPERIMENT\",\"hypothesis\":\"Holds\"}", ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_093"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A chaos experiment with a runbook is refused with KAZ_VAL_094")
    void createChaosExperiment_withRunbook_answers422() throws Exception {
        // Arrange: a complete experiment that also names a runbook.
        String drill = CHAOS_DRILL.replace("{\"type\"", "{\"runbookId\":\"" + runbookId + "\",\"type\"");

        // Act and Assert
        postDrill(drillBody(drill, ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_094"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("An update that turns a procedure test into a chaos experiment replaces the drill details whole")
    void updateProcedureTestToChaos_replacesTheDrillDetails() throws Exception {
        // Arrange: a procedure test.
        String ticketId = read(postDrill(drillBody(procedureTest(runbookId), ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act: the owner sends the experiment as the new drill details.
        mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant),
                        "{\"drill\":" + CHAOS_DRILL + "}"))
                .andExpect(status().is2xxSuccessful());

        // Assert: the runbook and the old interval are gone; the experiment and the control are stored.
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid "
                        + "AND drill_type::text = 'CHAOS_EXPERIMENT' AND drill_runbook_id IS NULL "
                        + "AND drill_interval_months = 3 AND drill_rollback = 'Scale back to three pods' "
                        + "AND control_id = ?::uuid",
                ticketId, controlId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A runbook of another organization is refused with KAZ_VAL_081 and creates no ticket")
    void createDrillTicket_foreignRunbook_answers422() throws Exception {
        // Arrange: a runbook of another organization.
        Tenant other = newTenant();
        String foreignRunbook = createRunbook(other);

        // Act and Assert
        postDrill(drillBody(procedureTest(foreignRunbook), ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_081"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("Assigning an agent to a drill ticket queues a PLAN run, like for any ticket")
    void createDrillTicket_agentAssignee_queuesAPlanRun() throws Exception {
        // Arrange: a routine agent that can be fired.
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        giveAgentToTenantOwner(tenant, agentId);
        mockMvc.perform(in(tenant, put("/organizations/" + tenant.id() + "/agents/" + agentId + "/routine"),
                        ownerJwt(tenant), "{\"routineId\":\"" + ROUTINE_ID + "\",\"routineSecret\":\"" + SECRET + "\"}"))
                .andExpect(status().isOk());
        doReturn(new RoutineFireResult(RoutineFireStatus.FIRED, 200, "https://claude.ai/code/session_test"))
                .when(anthropicRoutineClient).fire(eq(ROUTINE_ID), eq(SECRET), anyString());
        publishAgentWorkflows(tenant);

        // Act: the owner creates a drill ticket assigned to the agent.
        String ticketId = read(postDrill(drillBody(procedureTest(runbookId), "\"" + agentId + "\""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Assert: exactly one run, of kind PLAN, for the agent.
        assertThat(count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid AND kind::text = 'PLAN' "
                + "AND agent_user_id = ?::uuid", ticketId, agentId)).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid", ticketId))
                .isEqualTo(1L);
    }
}
