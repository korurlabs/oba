package com.korur.oba.apps.kazan.alertroute.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.helper.AlertmanagerIncidentHandler;
import com.korur.oba.connect.alertmanager.dto.request.AlertmanagerAlertRequest;
import com.korur.oba.connect.alertmanager.dto.request.AlertmanagerWebhookRequest;
import com.korur.oba.connect.alertmanager.dto.response.AlertmanagerWebhookResponse;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;

/**
 * An alert route that names a playbook, over HTTP and through the alert handler on the real application and
 * database: the route answers with the playbook's key and title, refuses a playbook the organization does not have
 * live, hands the playbook to every incident it opens without assigning anyone or starting an agent, and keeps the
 * playbook from being deleted while it names it.
 */
class AlertRoutePlaybookIT extends AbstractAgentIT {

    @Autowired
    private AlertmanagerIncidentHandler alertmanagerIncidentHandler;

    private Tenant tenant;
    private String boardId;
    private String playbookId;
    private String playbookKey;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "R" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        String runbookId = read(mockMvc.perform(in(tenant, post("/kazan/runbooks"), ownerJwt(tenant),
                        "{\"title\":\"Fail over\",\"steps\":[{\"title\":\"Fail over\",\"instructions\":"
                                + "\"Promote the replica.\",\"expectedOutcome\":\"Writes succeed.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        MvcResult playbook = mockMvc.perform(in(tenant, post("/kazan/playbooks"), ownerJwt(tenant),
                        "{\"title\":\"Database outage\",\"runbooks\":[{\"runbookId\":\"" + runbookId
                                + "\",\"condition\":\"When the primary is unreachable\"}]}"))
                .andExpect(status().isCreated()).andReturn();
        playbookId = read(playbook, "$.data.id");
        playbookKey = read(playbook, "$.data.key");
    }

    private String routeBody(String systemKey, boolean isDefault, String routePlaybookId) {
        String playbookField = "null";
        if (routePlaybookId != null) {
            playbookField = "\"" + routePlaybookId + "\"";
        }
        return "{\"systemKey\":\"" + systemKey + "\",\"boardId\":\"" + boardId + "\",\"isDefault\":" + isDefault
                + ",\"playbookId\":" + playbookField + "}";
    }

    private String createRoute(String systemKey, boolean isDefault, String routePlaybookId) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/alert-routes"), ownerJwt(tenant),
                        routeBody(systemKey, isDefault, routePlaybookId)))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static AlertmanagerWebhookRequest firing(String fingerprint, String system) {
        AlertmanagerAlertRequest alert = new AlertmanagerAlertRequest("firing", Map.of("system", system), null,
                Instant.now(), null, null, fingerprint);
        return new AlertmanagerWebhookRequest("4", null, null, null, null, null, null, null, null, List.of(alert));
    }

    @Test
    @DisplayName("A route names a live playbook and answers with its key and title; an update without one clears it")
    void createThenUpdate_namesThenClearsThePlaybook() throws Exception {
        // Act and Assert: the created route carries the playbook.
        String routeId = read(mockMvc.perform(in(tenant, post("/kazan/alert-routes"), ownerJwt(tenant),
                        routeBody("database", false, playbookId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.playbookId").value(playbookId))
                .andExpect(jsonPath("$.data.playbookKey").value(playbookKey))
                .andExpect(jsonPath("$.data.playbookTitle").value("Database outage"))
                .andReturn(), "$.data.id");

        // Act and Assert: a full update without a playbook clears it.
        mockMvc.perform(in(tenant, put("/kazan/alert-routes/" + routeId), ownerJwt(tenant),
                        "{\"boardId\":\"" + boardId + "\",\"isDefault\":false,\"playbookId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.playbookId").doesNotExist())
                .andExpect(jsonPath("$.data.playbookKey").doesNotExist());
    }

    @Test
    @DisplayName("A route naming a deleted or unknown playbook is refused with 422 KAZ_VAL_095 on create and update")
    void unknownPlaybook_isRefusedWith422() throws Exception {
        // Arrange: a route without a playbook, and an id no playbook of the organization has.
        String routeId = createRoute("cache", false, null);
        String unknownPlaybookId = UUID.randomUUID().toString();

        // Act and Assert: create and update are both refused, naming the playbook.
        mockMvc.perform(in(tenant, post("/kazan/alert-routes"), ownerJwt(tenant),
                        routeBody("queue", false, unknownPlaybookId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_095"))
                .andExpect(jsonPath("$.error.errorValues.playbookId").value(unknownPlaybookId));
        mockMvc.perform(in(tenant, put("/kazan/alert-routes/" + routeId), ownerJwt(tenant),
                        "{\"boardId\":\"" + boardId + "\",\"isDefault\":false,\"playbookId\":\""
                                + unknownPlaybookId + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_095"));
    }

    @Test
    @DisplayName("A playbook an alert route names is refused for delete with 409 KAZ_STA_042 naming the route, "
            + "and may go once the route is deleted")
    void playbookUsedByRoute_isRefusedUntilTheRouteGoes() throws Exception {
        // Arrange: a route names the playbook.
        String routeId = createRoute("payments", false, playbookId);

        // Act and Assert: the delete is refused naming the route's system key and no ticket.
        mockMvc.perform(in(tenant, delete("/kazan/playbooks/" + playbookId), ownerJwt(tenant), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_042"))
                .andExpect(jsonPath("$.error.errorValues.alertRouteSystemKeys[0]").value("payments"))
                .andExpect(jsonPath("$.error.errorValues.ticketKeys.length()").value(0));

        // Act and Assert: without the route the playbook may go.
        mockMvc.perform(in(tenant, delete("/kazan/alert-routes/" + routeId), ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(in(tenant, delete("/kazan/playbooks/" + playbookId), ownerJwt(tenant), null))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("An alert of a mapped system whose route names a playbook opens the incident with it, while the "
            + "default route without one adds none")
    void alertThroughMappedRouteWithPlaybook_opensTheIncidentWithThePlaybook() throws Exception {
        // Arrange: the mapped route names the playbook, the default route does not.
        createRoute("database", false, playbookId);
        createRoute("fallback", true, null);
        UUID organizationId = UUID.fromString(tenant.id());

        // Act
        alertmanagerIncidentHandler.handle(organizationId, firing("fp-mapped", "database"));
        alertmanagerIncidentHandler.handle(organizationId, firing("fp-other", "unmapped"));

        // Assert
        assertThat(jdbcTemplate.queryForObject("SELECT incident_playbook_id FROM kazan.tickets "
                + "WHERE board_id = ?::uuid AND incident_key = 'fp-mapped'", UUID.class, boardId))
                .isEqualTo(UUID.fromString(playbookId));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid "
                + "AND incident_key = 'fp-other' AND incident_playbook_id IS NULL", Long.class, boardId))
                .isEqualTo(1L);
    }

    @Test
    @DisplayName("An alert through a route with a playbook opens one unassigned incident worked by that playbook, "
            + "starts no agent, and a repeated alert writes nothing")
    void alertThroughRouteWithPlaybook_opensTheIncidentWithThePlaybook() throws Exception {
        // Arrange: a mapped route without a playbook, and the default route with one.
        createRoute("api", false, null);
        createRoute("fallback", true, playbookId);
        UUID organizationId = UUID.fromString(tenant.id());

        // Act: an alert of an unmapped system fires twice, and one of the mapped system once.
        AlertmanagerWebhookResponse first = alertmanagerIncidentHandler.handle(organizationId,
                firing("fp-db", "database"));
        AlertmanagerWebhookResponse repeated = alertmanagerIncidentHandler.handle(organizationId,
                firing("fp-db", "database"));
        alertmanagerIncidentHandler.handle(organizationId, firing("fp-api", "api"));

        // Assert: one incident per fingerprint; the default route's playbook is on its incident only.
        assertThat(first.created()).isEqualTo(1);
        assertThat(repeated.created()).isZero();
        List<Map<String, Object>> incidents = jdbcTemplate.queryForList("""
                SELECT id, incident_key, incident_playbook_id FROM kazan.tickets
                WHERE board_id = ?::uuid AND type = 'INCIDENT' ORDER BY incident_key
                """, boardId);
        assertThat(incidents).hasSize(2);
        assertThat(incidents.get(0).get("incident_key")).isEqualTo("fp-api");
        assertThat(incidents.get(0).get("incident_playbook_id")).isNull();
        assertThat(incidents.get(1).get("incident_key")).isEqualTo("fp-db");
        assertThat(incidents.get(1).get("incident_playbook_id")).isEqualTo(UUID.fromString(playbookId));
        Object incidentId = incidents.get(1).get("id");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM kazan.ticket_assignees WHERE ticket_id = ?",
                Long.class, incidentId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM kaya.agent_runs WHERE ticket_id = ?",
                Long.class, incidentId)).isZero();
    }
}
