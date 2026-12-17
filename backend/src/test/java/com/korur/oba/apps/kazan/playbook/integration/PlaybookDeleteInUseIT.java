package com.korur.oba.apps.kazan.playbook.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 4. Internal
import com.korur.oba.shrine.agent.support.AbstractAgentIT;

/**
 * The delete of a playbook that tickets use, over HTTP on the real application and database: an open incident or
 * response exercise that names the playbook blocks the delete with the ticket keys, and done tickets do not.
 */
class PlaybookDeleteInUseIT extends AbstractAgentIT {

    private Tenant tenant;
    private String boardId;
    private String sprintId;
    private String playbookId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "P" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), ownerJwt(tenant),
                "{\"name\":\"Sprint\"}")).andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        String runbookId = read(mockMvc.perform(in(tenant, post("/kazan/runbooks"), ownerJwt(tenant),
                        "{\"title\":\"Fail over\","
                        + "\"controlIds\":[],\"assetIds\":[],\"steps\":[{\"title\":\"Fail over\",\"instructions\":"
                                + "\"Promote the replica.\",\"expectedOutcome\":\"Writes succeed.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        playbookId = read(mockMvc.perform(in(tenant, post("/kazan/playbooks"), ownerJwt(tenant),
                        "{\"title\":\"Database outage\",\"controlIds\":[],\"runbookIds\":[\"" + runbookId + "\"]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String createTicket(String typeFields) throws Exception {
        String body = "{\"title\":\"Database down\",\"description\":\"Writes fail.\",\"status\":\"TODO\","
                + "\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"," + typeFields + "}";
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant), body))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.key");
    }

    @Test
    @DisplayName("A playbook named by an open incident and an open response exercise is refused for delete with "
            + "409 KAZ_STA_042 naming both tickets, and may go once both are done")
    void playbookUsedByOpenTickets_isRefusedUntilTheyAreDone() throws Exception {
        // Arrange: an incident and a response exercise work the playbook.
        String incidentKey = createTicket("\"type\":\"INCIDENT\",\"priority\":\"P3\",\"playbookId\":\""
                + playbookId + "\"");
        String exerciseKey = createTicket("\"type\":\"DRILL\",\"priority\":\"MEDIUM\",\"drill\":{\"type\":"
                + "\"RESPONSE_EXERCISE\",\"playbookId\":\"" + playbookId + "\",\"intervalMonths\":12}");

        // Act and Assert: the delete is refused naming both tickets, oldest first.
        mockMvc.perform(in(tenant, delete("/kazan/playbooks/" + playbookId), ownerJwt(tenant), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_042"))
                .andExpect(jsonPath("$.error.errorValues.ticketKeys.length()").value(2))
                .andExpect(jsonPath("$.error.errorValues.ticketKeys[0]").value(incidentKey))
                .andExpect(jsonPath("$.error.errorValues.ticketKeys[1]").value(exerciseKey));

        // Act and Assert: done tickets no longer block the delete.
        jdbcTemplate.update("UPDATE kazan.tickets SET status = 'DONE' WHERE board_id = ?::uuid",
                boardId);
        mockMvc.perform(in(tenant, delete("/kazan/playbooks/" + playbookId), ownerJwt(tenant), null))
                .andExpect(status().isNoContent());
    }
}
