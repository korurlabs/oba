package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.support.TicketFullPutBody;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;

/**
 * The playbook an incident is worked by, over HTTP on the real application and database: set on create and on update
 * and read back with its key and title, refused on a ticket of another type and from another organization, removed
 * by clearPlaybook or by moving the ticket off INCIDENT, and left out of the detail once the playbook is deleted.
 */
class TicketIncidentPlaybookIT extends AbstractAgentIT {

    private Tenant tenant;
    private String boardId;
    private String sprintId;
    private String playbookId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "I" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), ownerJwt(tenant),
                "{\"name\":\"Sprint\"}")).andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        playbookId = createPlaybook(tenant, "Database outage");
    }

    private String createPlaybook(Tenant owner, String title) throws Exception {
        String runbookId = read(mockMvc.perform(in(owner, post("/kazan/runbooks"), ownerJwt(owner),
                        "{\"title\":\"Fail over\","
                        + "\"controlIds\":[],\"assetIds\":[],\"steps\":[{\"title\":\"Fail over\",\"instructions\":"
                                + "\"Promote the replica.\",\"expectedOutcome\":\"Writes succeed.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        return read(mockMvc.perform(in(owner, post("/kazan/playbooks"), ownerJwt(owner),
                        "{\"title\":\"" + title + "\",\"controlIds\":[],\"runbookIds\":[\"" + runbookId + "\"]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    /** A ticket body of the given type and priority, naming the playbook when it is not null. */
    private String ticketBody(String type, String priority, String playbook) {
        String playbookJson = "";
        if (playbook != null) {
            playbookJson = ",\"playbookId\":\"" + playbook + "\"";
        }
        return "{\"title\":\"Database down\",\"description\":\"Writes fail.\",\"type\":\"" + type
                + "\",\"priority\":\"" + priority + "\",\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\""
                + sprintId + "\"" + playbookJson + "}";
    }

    private ResultActions postTicket(String body) throws Exception {
        return mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant), body));
    }

    private String createdIncident(String playbook) throws Exception {
        return read(postTicket(ticketBody("INCIDENT", "P3", playbook)).andExpect(status().is2xxSuccessful())
                .andReturn(), "$.data.id");
    }

    /** Reads the ticket, sends every field back with the given request fields replaced, and answers the update. */
    private ResultActions putTicket(String ticketId, String changes) throws Exception {
        String path = "/kazan/boards/" + boardId + "/tickets/" + ticketId;
        String stored = mockMvc.perform(in(tenant, get(path), ownerJwt(tenant), null))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return mockMvc.perform(in(tenant, put(path), ownerJwt(tenant), TicketFullPutBody.of(stored, changes)));
    }

    private ResultActions getTicket(String ticketId) throws Exception {
        return mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant),
                null));
    }

    private long ticketsWithPlaybook(String ticketId, String playbook) {
        return count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND incident_playbook_id = ?::uuid",
                ticketId, playbook);
    }

    private long ticketsWithoutPlaybook(String ticketId) {
        return count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND incident_playbook_id IS NULL",
                ticketId);
    }

    private long ticketsOnBoard() {
        return count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId);
    }

    @Test
    @DisplayName("An incident created with a playbook is read back with the playbook's ID, key and title")
    void createIncident_withPlaybook_returnsThePlaybook() throws Exception {
        // Act
        String ticketId = createdIncident(playbookId);

        // Assert
        getTicket(ticketId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("INCIDENT"))
                .andExpect(jsonPath("$.data.playbookId").value(playbookId))
                .andExpect(jsonPath("$.data.playbookKey").value("KPBK-01"))
                .andExpect(jsonPath("$.data.playbookTitle").value("Database outage"));
        assertThat(ticketsWithPlaybook(ticketId, playbookId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An incident without a playbook reads back without one")
    void createIncident_withoutPlaybook_returnsNoPlaybook() throws Exception {
        // Act
        String ticketId = createdIncident(null);

        // Assert
        getTicket(ticketId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.playbookId").doesNotExist())
                .andExpect(jsonPath("$.data.playbookKey").doesNotExist());
    }

    @Test
    @DisplayName("A ticket of another type with a playbook is refused with KAZ_VAL_096 and creates no ticket")
    void createBug_withPlaybook_answers096() throws Exception {
        // Act and Assert
        postTicket(ticketBody("BUG", "MEDIUM", playbookId))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_096"))
                .andExpect(jsonPath("$.error.errorValues.type").value("BUG"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A playbook of another organization is refused with KAZ_VAL_095 and creates no ticket")
    void createIncident_foreignPlaybook_answers095() throws Exception {
        // Arrange
        Tenant other = newTenant();
        String foreignPlaybook = createPlaybook(other, "Foreign outage");

        // Act and Assert
        postTicket(ticketBody("INCIDENT", "P3", foreignPlaybook))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_095"))
                .andExpect(jsonPath("$.error.errorValues.playbookId").value(foreignPlaybook));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("An update sets a playbook, keeps it when the update names none, and clearPlaybook removes it")
    void updateIncident_setKeepAndClearThePlaybook() throws Exception {
        // Arrange
        String ticketId = createdIncident(null);

        // Act and Assert: the update names a playbook.
        putTicket(ticketId, "{\"playbookId\":\"" + playbookId + "\"}").andExpect(status().isOk());
        assertThat(ticketsWithPlaybook(ticketId, playbookId)).isEqualTo(1L);

        // Act and Assert: an update without playbook fields keeps it.
        putTicket(ticketId, "{\"title\":\"Database still down\"}").andExpect(status().isOk());
        assertThat(ticketsWithPlaybook(ticketId, playbookId)).isEqualTo(1L);

        // Act and Assert: clearPlaybook removes it, even next to a playbook ID.
        putTicket(ticketId, "{\"playbookId\":\"" + playbookId + "\",\"clearPlaybook\":true}")
                .andExpect(status().isOk());
        assertThat(ticketsWithoutPlaybook(ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that moves an incident to another type is refused with KAZ_VAL_115 and keeps its playbook")
    void updateIncidentToBug_answers115AndKeepsThePlaybook() throws Exception {
        // Arrange
        String ticketId = createdIncident(playbookId);

        // Act and Assert
        putTicket(ticketId, "{\"type\":\"BUG\",\"priority\":\"MEDIUM\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_115"));

        // Assert
        assertThat(ticketsWithPlaybook(ticketId, playbookId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update of a ticket of another type that names a playbook is refused with KAZ_VAL_096")
    void updateBug_withPlaybook_answers096() throws Exception {
        // Arrange
        String ticketId = read(postTicket(ticketBody("BUG", "MEDIUM", null)).andExpect(status().is2xxSuccessful())
                .andReturn(), "$.data.id");

        // Act and Assert
        putTicket(ticketId, "{\"playbookId\":\"" + playbookId + "\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_096"));
        assertThat(ticketsWithoutPlaybook(ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An incident whose playbook is deleted after it is done reads back without the playbook")
    void incidentWithDeletedPlaybook_readsWithoutThePlaybook() throws Exception {
        // Arrange: the incident is done, so the playbook may be deleted.
        String ticketId = createdIncident(playbookId);
        jdbcTemplate.update("UPDATE kazan.tickets SET status = 'DONE' WHERE id = ?::uuid", ticketId);
        mockMvc.perform(in(tenant, delete("/kazan/playbooks/" + playbookId), ownerJwt(tenant), null))
                .andExpect(status().isNoContent());

        // Act and Assert
        getTicket(ticketId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.playbookKey").doesNotExist())
                .andExpect(jsonPath("$.data.playbookTitle").doesNotExist());
    }
}
