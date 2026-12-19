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
    private String playbookId;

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
        playbookId = createPlaybook(tenant, runbookId);
    }

    private String createPlaybook(Tenant owner, String runbook) throws Exception {
        return read(mockMvc.perform(in(owner, post("/kazan/playbooks"), ownerJwt(owner),
                        "{\"title\":\"Database outage\",\"controlIds\":[],\"runbookIds\":[\"" + runbook + "\"]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static String responseExercise(String playbook) {
        return "{\"type\":\"RESPONSE_EXERCISE\",\"playbookId\":\"" + playbook + "\",\"intervalMonths\":12}";
    }

    private static String chaosUnder(String playbook) {
        return CHAOS_DRILL.replace("{\"type\"", "{\"playbookId\":\"" + playbook + "\",\"type\"");
    }

    private String createRunbook(Tenant owner) throws Exception {
        return read(mockMvc.perform(in(owner, post("/kazan/runbooks"), ownerJwt(owner),
                        "{\"title\":\"Backup restore\","
                        + "\"controlIds\":[],\"assetIds\":[],\"steps\":[{\"title\":\"Restore\",\"instructions\":"
                                + "\"Restore the latest backup.\",\"expectedOutcome\":\"Rows match.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String createControl(Tenant owner) throws Exception {
        return read(mockMvc.perform(in(owner, post("/kazan/compliance/controls"), ownerJwt(owner),
                        "{\"name\":\"Backups restore " + uniqueSuffix() + "\",\"expected\":\"Restored\","
                                + "\"weight\":5}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static final String[] EXPERIMENT_FIELDS = {"hypothesis", "scope", "allowedFaults", "abortConditions",
            "rollback"};

    /** The chaos drill with one experiment field left out, or sent with the given value when it is not null. */
    private static String chaosWith(String field, String value) {
        StringBuilder drill = new StringBuilder("{\"type\":\"CHAOS_EXPERIMENT\",\"intervalMonths\":3");
        for (String name : EXPERIMENT_FIELDS) {
            String sent = name.equals(field) ? value : "Some " + name;
            if (sent != null) {
                drill.append(",\"").append(name).append("\":\"").append(sent).append("\"");
            }
        }
        return drill.append("}").toString();
    }

    private String createdChaosTicket() throws Exception {
        return read(postDrill(drillBody(CHAOS_DRILL, "")).andExpect(status().is2xxSuccessful()).andReturn(),
                "$.data.id");
    }

    private ResultActions putTicket(String ticketId, String body) throws Exception {
        return mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant),
                body));
    }

    private long fiveExperimentFieldsNull(String ticketId) {
        return count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND drill_hypothesis IS NULL "
                + "AND drill_scope IS NULL AND drill_allowed_faults IS NULL AND drill_abort_conditions IS NULL "
                + "AND drill_rollback IS NULL", ticketId);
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
    @DisplayName("A chaos experiment missing one field, or sending it blank, is refused with KAZ_VAL_093 naming it")
    void createChaosExperiment_eachFieldMissingOrBlank_answers093NamingIt() throws Exception {
        for (String field : EXPERIMENT_FIELDS) {
            for (String value : new String[] {null, "   "}) {
                // Act and Assert
                postDrill(drillBody(chaosWith(field, value), ""))
                        .andExpect(status().isUnprocessableEntity())
                        .andExpect(jsonPath("$.error.code").value("KAZ_VAL_093"))
                        .andExpect(jsonPath("$.error.errorValues.type").value("CHAOS_EXPERIMENT"))
                        .andExpect(jsonPath("$.error.errorValues.fields.length()").value(1))
                        .andExpect(jsonPath("$.error.errorValues.fields[0]").value(field));
            }
        }
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A chaos experiment missing several fields names all of them in one 093")
    void createChaosExperiment_severalFieldsMissing_answers093NamingAll() throws Exception {
        // Act and Assert
        postDrill(drillBody("{\"type\":\"CHAOS_EXPERIMENT\",\"hypothesis\":\"Holds\"}", ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_093"))
                .andExpect(jsonPath("$.error.errorValues.fields.length()").value(4));
    }

    @Test
    @DisplayName("A procedure test with any one experiment field is refused with KAZ_VAL_094 naming it")
    void createProcedureTest_eachExperimentField_answers094NamingIt() throws Exception {
        for (String field : EXPERIMENT_FIELDS) {
            // Act and Assert
            postDrill(drillBody("{\"type\":\"PROCEDURE_TEST\",\"runbookId\":\"" + runbookId + "\",\"" + field
                    + "\":\"Something\"}", ""))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_094"))
                    .andExpect(jsonPath("$.error.errorValues.type").value("PROCEDURE_TEST"))
                    .andExpect(jsonPath("$.error.errorValues.fields[0]").value(field));
        }
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A ticket of another type with drill details is refused with KAZ_VAL_085")
    void createFeatureTicket_withDrill_answers085() throws Exception {
        // Act and Assert
        postDrill(drillBody(procedureTest(runbookId), "").replace("\"type\":\"DRILL\"", "\"type\":\"FEATURE\""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_085"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A drill type that is not one of the two values is refused as an unknown value")
    void createDrillTicket_unknownDrillType_isRefused() throws Exception {
        // Act and Assert
        postDrill(drillBody("{\"type\":\"BACKUP_RESTORE\",\"runbookId\":\"" + runbookId + "\"}", ""))
                .andExpect(status().is4xxClientError());
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("An experiment field over its limit is refused with GEN_VAL_001 and an at-limit one is stored")
    void createChaosExperiment_fieldOverItsLimit_answers422() throws Exception {
        int[] limits = {2000, 5000, 2000, 2000, 5000};
        for (int index = 0; index < EXPERIMENT_FIELDS.length; index++) {
            // Act and Assert: one character over the limit.
            postDrill(drillBody(chaosWith(EXPERIMENT_FIELDS[index], "x".repeat(limits[index] + 1)), ""))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
        assertThat(ticketsOnBoard()).isZero();

        // Act and Assert: exactly at the limits the ticket is created.
        StringBuilder atLimit = new StringBuilder("{\"type\":\"CHAOS_EXPERIMENT\"");
        for (int index = 0; index < EXPERIMENT_FIELDS.length; index++) {
            atLimit.append(",\"").append(EXPERIMENT_FIELDS[index]).append("\":\"").append("x".repeat(limits[index]))
                    .append("\"");
        }
        postDrill(drillBody(atLimit.append("}").toString(), "")).andExpect(status().is2xxSuccessful());
    }

    @Test
    @DisplayName("An update that turns a chaos experiment into a procedure test with a runbook clears the five fields")
    void updateChaosToProcedureTest_withRunbook_clearsTheFields() throws Exception {
        // Arrange
        String ticketId = createdChaosTicket();

        // Act
        putTicket(ticketId, "{\"drill\":" + procedureTest(runbookId) + "}").andExpect(status().is2xxSuccessful());

        // Assert
        assertThat(fiveExperimentFieldsNull(ticketId)).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND drill_runbook_id = ?::uuid "
                + "AND drill_type::text = 'PROCEDURE_TEST'", ticketId, runbookId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that turns a chaos experiment into a procedure test without a runbook is refused with 093")
    void updateChaosToProcedureTest_withoutRunbook_answers093() throws Exception {
        // Arrange
        String ticketId = createdChaosTicket();

        // Act and Assert: the stored experiment is untouched.
        putTicket(ticketId, "{\"drill\":{\"type\":\"PROCEDURE_TEST\"}}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_093"))
                .andExpect(jsonPath("$.error.errorValues.fields[0]").value("runbookId"));
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid "
                + "AND drill_type::text = 'CHAOS_EXPERIMENT' AND drill_rollback = 'Scale back to three pods'",
                ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update without drill keeps the stored experiment fields")
    void updateWithoutDrill_keepsTheExperimentFields() throws Exception {
        // Arrange
        String ticketId = createdChaosTicket();

        // Act
        putTicket(ticketId, "{\"title\":\"Renamed drill\"}").andExpect(status().is2xxSuccessful());

        // Assert
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND title = 'Renamed drill' "
                + "AND drill_type::text = 'CHAOS_EXPERIMENT' AND drill_hypothesis = 'Checkout stays up' "
                + "AND drill_scope = 'API pods in staging' AND drill_allowed_faults = 'Kill one pod' "
                + "AND drill_abort_conditions = 'Error rate above 5%' "
                + "AND drill_rollback = 'Scale back to three pods'", ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that moves a drill to FEATURE is refused with KAZ_VAL_115 and keeps the drill as stored")
    void updateTypeToFeature_answers115AndKeepsTheDrill() throws Exception {
        // Arrange
        String ticketId = createdChaosTicket();

        // Act and Assert: the change is refused and names both types.
        putTicket(ticketId, "{\"title\":\"Renamed\",\"type\":\"FEATURE\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_115"))
                .andExpect(jsonPath("$.error.errorValues.type").value("FEATURE"))
                .andExpect(jsonPath("$.error.errorValues.storedType").value("DRILL"));

        // Assert: nothing changed, the title and the experiment included.
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND type::text = 'DRILL' "
                + "AND title = 'Backup restore drill' AND drill_type::text = 'CHAOS_EXPERIMENT' "
                + "AND drill_hypothesis = 'Checkout stays up' AND drill_rollback = 'Scale back to three pods'",
                ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that moves a bug to INCIDENT is refused with KAZ_VAL_115 and keeps the bug as stored")
    void updateBugTypeToIncident_answers115AndKeepsTheBug() throws Exception {
        // Arrange: a bug on the same board.
        String ticketId = read(postDrill("{\"title\":\"Slow page\",\"type\":\"BUG\",\"priority\":\"MEDIUM\","
                + "\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"}")
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act and Assert
        putTicket(ticketId, "{\"type\":\"INCIDENT\",\"priority\":\"P1\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_115"))
                .andExpect(jsonPath("$.error.errorValues.type").value("INCIDENT"))
                .andExpect(jsonPath("$.error.errorValues.storedType").value("BUG"));

        // Assert: the bug keeps its type and priority.
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND type::text = 'BUG' "
                + "AND priority::text = 'MEDIUM'", ticketId)).isEqualTo(1L);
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
    @DisplayName("A response exercise is created and read back with its playbook's key and title and no runbook")
    void createAndGetResponseExercise_returnsThePlaybook() throws Exception {
        // Arrange and Act
        String ticketId = read(postDrill(drillBody(responseExercise(playbookId), ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Assert
        getTicket(ticketId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.drill.type").value("RESPONSE_EXERCISE"))
                .andExpect(jsonPath("$.data.drill.playbookId").value(playbookId))
                .andExpect(jsonPath("$.data.drill.playbookKey").value("KPBK-01"))
                .andExpect(jsonPath("$.data.drill.playbookTitle").value("Database outage"))
                .andExpect(jsonPath("$.data.drill.runbookId").doesNotExist())
                .andExpect(jsonPath("$.data.playbookId").doesNotExist());
    }

    @Test
    @DisplayName("A response exercise without a playbook is refused with KAZ_VAL_093 naming playbookId")
    void createResponseExercise_noPlaybook_answers093() throws Exception {
        // Act and Assert
        postDrill(drillBody("{\"type\":\"RESPONSE_EXERCISE\"}", ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_093"))
                .andExpect(jsonPath("$.error.errorValues.type").value("RESPONSE_EXERCISE"))
                .andExpect(jsonPath("$.error.errorValues.fields[0]").value("playbookId"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A response exercise with a runbook or an experiment field is refused with KAZ_VAL_094")
    void createResponseExercise_runbookOrExperimentField_answers094() throws Exception {
        // Act and Assert: a runbook.
        postDrill(drillBody(responseExercise(playbookId).replace("{\"type\"",
                "{\"runbookId\":\"" + runbookId + "\",\"type\""), ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_094"))
                .andExpect(jsonPath("$.error.errorValues.fields[0]").value("runbookId"));

        // Act and Assert: an experiment field.
        postDrill(drillBody(responseExercise(playbookId).replace("{\"type\"", "{\"scope\":\"Staging\",\"type\""),
                ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_094"))
                .andExpect(jsonPath("$.error.errorValues.fields[0]").value("scope"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A procedure test with a playbook is refused with KAZ_VAL_094 naming playbookId")
    void createProcedureTest_withPlaybook_answers094() throws Exception {
        // Act and Assert
        postDrill(drillBody("{\"type\":\"PROCEDURE_TEST\",\"runbookId\":\"" + runbookId + "\",\"playbookId\":\""
                + playbookId + "\"}", ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_094"))
                .andExpect(jsonPath("$.error.errorValues.type").value("PROCEDURE_TEST"))
                .andExpect(jsonPath("$.error.errorValues.fields[0]").value("playbookId"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A chaos experiment is created with a playbook as the response under test, and without one")
    void createChaosExperiment_withAndWithoutPlaybook_isCreated() throws Exception {
        // Act
        String underTest = read(postDrill(drillBody(chaosUnder(playbookId), ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        String plain = createdChaosTicket();

        // Assert
        getTicket(underTest)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.drill.playbookId").value(playbookId))
                .andExpect(jsonPath("$.data.drill.playbookKey").value("KPBK-01"));
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND drill_playbook_id IS NULL",
                plain)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that turns a procedure test into a response exercise stores the playbook and drops the "
            + "runbook")
    void updateProcedureTestToResponseExercise_storesThePlaybook() throws Exception {
        // Arrange
        String ticketId = read(postDrill(drillBody(procedureTest(runbookId), ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act
        putTicket(ticketId, "{\"drill\":" + responseExercise(playbookId) + "}").andExpect(status().isOk());

        // Assert
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid "
                + "AND drill_type::text = 'RESPONSE_EXERCISE' AND drill_playbook_id = ?::uuid "
                + "AND drill_runbook_id IS NULL", ticketId, playbookId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that turns a response exercise into a procedure test with a runbook drops the playbook")
    void updateResponseExerciseToProcedureTest_dropsThePlaybook() throws Exception {
        // Arrange
        String ticketId = read(postDrill(drillBody(responseExercise(playbookId), ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act
        putTicket(ticketId, "{\"drill\":" + procedureTest(runbookId) + "}").andExpect(status().isOk());

        // Assert
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid "
                + "AND drill_type::text = 'PROCEDURE_TEST' AND drill_runbook_id = ?::uuid "
                + "AND drill_playbook_id IS NULL", ticketId, runbookId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that sends the chaos drill without its playbook drops the playbook, and an update "
            + "without drill keeps it")
    void updateChaosWithPlaybook_withoutPlaybookDropsIt_withoutDrillKeepsIt() throws Exception {
        // Arrange
        String ticketId = read(postDrill(drillBody(chaosUnder(playbookId), ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act and Assert: an update without drill keeps the playbook.
        putTicket(ticketId, "{\"title\":\"Renamed\"}").andExpect(status().isOk());
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND drill_playbook_id = ?::uuid",
                ticketId, playbookId)).isEqualTo(1L);

        // Act and Assert: the same chaos drill sent without a playbook drops it.
        putTicket(ticketId, "{\"drill\":" + CHAOS_DRILL + "}").andExpect(status().isOk());
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND drill_playbook_id IS NULL "
                + "AND drill_type::text = 'CHAOS_EXPERIMENT'", ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that moves a response exercise off DRILL is refused and keeps the playbook")
    void updateResponseExerciseToFeature_answers115AndKeepsThePlaybook() throws Exception {
        // Arrange
        String ticketId = read(postDrill(drillBody(responseExercise(playbookId), ""))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act and Assert
        putTicket(ticketId, "{\"type\":\"FEATURE\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_115"));

        // Assert
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND type::text = 'DRILL' "
                + "AND drill_type::text = 'RESPONSE_EXERCISE' AND drill_playbook_id = ?::uuid", ticketId, playbookId))
                .isEqualTo(1L);
    }

    @Test
    @DisplayName("A playbook of another organization is refused with KAZ_VAL_095 and creates no ticket")
    void createResponseExercise_foreignPlaybook_answers095() throws Exception {
        // Arrange: a playbook of another organization.
        Tenant other = newTenant();
        String foreignPlaybook = createPlaybook(other, createRunbook(other));

        // Act and Assert
        postDrill(drillBody(responseExercise(foreignPlaybook), ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_095"))
                .andExpect(jsonPath("$.error.errorValues.playbookId").value(foreignPlaybook));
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
        doReturn(new RoutineFireResult(RoutineFireStatus.FIRED, 200, null, "https://claude.ai/code/session_test"))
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
