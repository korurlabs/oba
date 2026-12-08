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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
 * Drill tickets over HTTP on the real application and database: create and read back with their playbook, risks and
 * controls, the tenant check on playbook, risk and control ids of another organization, a risk delete that keeps its
 * link to a drill ticket, and the PLAN run that assigning an agent queues like on any other ticket.
 */
class TicketDrillIT extends AbstractAgentIT {

    private static final String SECRET = "sk-ant-routine-secret-0123456789";

    @MockitoSpyBean
    private AnthropicRoutineClient anthropicRoutineClient;

    private Tenant tenant;
    private String boardId;
    private String sprintId;
    private String playbookId;
    private String riskId;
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
        playbookId = createPlaybook(tenant);
        riskId = createRisk(tenant);
        controlId = createControl(tenant);
    }

    private String createPlaybook(Tenant owner) throws Exception {
        return read(mockMvc.perform(in(owner, post("/kazan/playbooks"), ownerJwt(owner),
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

    private String createRisk(Tenant owner) throws Exception {
        String asset = read(mockMvc.perform(in(owner, post("/kazan/compliance/assets"), ownerJwt(owner),
                        "{\"name\":\"AKS\",\"category\":\"INFRASTRUCTURE\",\"ownerRole\":\"Lead Engineer\","
                                + "\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\",\"availability\":\"LOW\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        return read(mockMvc.perform(in(owner, post("/kazan/compliance/risks"), ownerJwt(owner),
                        ("{\"title\":\"Backup loss\",\"ownerRole\":\"CISO\",\"likelihood\":5,\"impact\":4,"
                                + "\"treatment\":\"REDUCTION\",\"status\":\"OPEN\",\"approval\":\"DRAFT\","
                                + "\"assetIds\":[\"%s\"]}").formatted(asset)))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String drillBody(String playbook, String risk, String control, String assigneeIds) {
        return "{\"title\":\"Backup restore drill\",\"description\":\"Restore it.\",\"type\":\"DRILL\","
                + "\"priority\":\"MEDIUM\",\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId
                + "\",\"assigneeIds\":[" + assigneeIds + "],"
                + "\"drill\":{\"type\":\"BACKUP_RESTORE\",\"playbookId\":\"" + playbook + "\",\"intervalMonths\":6},"
                + "\"riskIds\":[\"" + risk + "\"],\"controlIds\":[\"" + control + "\"]}";
    }

    private ResultActions postDrill(String body) throws Exception {
        return mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant), body));
    }

    @Test
    @DisplayName("A drill ticket is created and read back with its drill details, risk and control")
    void createAndGetDrillTicket_returnsDrillRiskAndControl() throws Exception {
        // Arrange and Act: the owner creates the drill ticket.
        String ticketId = read(postDrill(drillBody(playbookId, riskId, controlId, ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Assert: the detail returns the type, the drill details and the linked risk and control.
        mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("DRILL"))
                .andExpect(jsonPath("$.data.drill.type").value("BACKUP_RESTORE"))
                .andExpect(jsonPath("$.data.drill.playbookId").value(playbookId))
                .andExpect(jsonPath("$.data.drill.intervalMonths").value(6))
                .andExpect(jsonPath("$.data.risks[0].id").value(riskId))
                .andExpect(jsonPath("$.data.controls[0].id").value(controlId));
    }

    @Test
    @DisplayName("A playbook of another organization is refused with KAZ_VAL_081 and creates no ticket")
    void createDrillTicket_foreignPlaybook_answers422() throws Exception {
        // Arrange: a playbook of another organization.
        Tenant other = newTenant();
        String foreignPlaybook = createPlaybook(other);

        // Act and Assert
        postDrill(drillBody(foreignPlaybook, riskId, controlId, ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_081"));
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId)).isZero();
    }

    @Test
    @DisplayName("A risk of another organization is refused with KAZ_VAL_082 and creates no ticket")
    void createDrillTicket_foreignRisk_answers422() throws Exception {
        // Arrange: a risk of another organization.
        String foreignRisk = createRisk(newTenant());

        // Act and Assert
        postDrill(drillBody(playbookId, foreignRisk, controlId, ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_082"));
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId)).isZero();
    }

    @Test
    @DisplayName("A control of another organization is refused with KAZ_VAL_083 and creates no ticket")
    void createDrillTicket_foreignControl_answers422() throws Exception {
        // Arrange: a control of another organization.
        String foreignControl = createControl(newTenant());

        // Act and Assert
        postDrill(drillBody(playbookId, riskId, foreignControl, ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_083"));
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId)).isZero();
    }

    @Test
    @DisplayName("Deleting a risk that a drill ticket proves succeeds and keeps the link")
    void deleteRisk_linkedToDrillTicket_succeedsAndKeepsTheLink() throws Exception {
        // Arrange: a drill ticket linked to the risk.
        String ticketId = read(postDrill(drillBody(playbookId, riskId, controlId, ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act: the owner deletes the risk.
        mockMvc.perform(in(tenant, delete("/kazan/compliance/risks/" + riskId), ownerJwt(tenant), null))
                .andExpect(status().isOk());

        // Assert: the risk is marked deleted and the ticket keeps its link row.
        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE id = ?::uuid AND deleted", riskId))
                .isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.ticket_risks WHERE ticket_id = ?::uuid AND risk_id = ?::uuid",
                ticketId, riskId)).isEqualTo(1L);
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
        String ticketId = read(postDrill(drillBody(playbookId, riskId, controlId, "\"" + agentId + "\""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Assert: exactly one run, of kind PLAN, for the agent.
        assertThat(count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid AND kind::text = 'PLAN' "
                + "AND agent_user_id = ?::uuid", ticketId, agentId)).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid", ticketId))
                .isEqualTo(1L);
    }
}
