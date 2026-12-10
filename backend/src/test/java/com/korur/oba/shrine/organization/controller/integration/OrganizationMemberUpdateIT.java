package com.korur.oba.shrine.organization.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

/**
 * Purpose:
 * Updating a person's membership of one organization against the real schema.
 *
 * Bigger picture:
 * The update is a full update of the membership; its positions come from a fixed list, such as CISO, and a risk
 * register shows them next to the risk owner. Only an ADMIN or OWNER of that organization updates a membership, an
 * agent never does, an agent's membership is never updated this way, the request names every position at once, and
 * an empty list clears them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
class OrganizationMemberUpdateIT extends AbstractAgentIT {

    private static MockHttpServletRequestBuilder memberPath(Tenant tenant, Object userId) {
        return put("/organizations/" + tenant.id() + "/members/" + userId);
    }

    private static String body(String... positions) {
        StringBuilder json = new StringBuilder("{\"positions\":[");
        for (int index = 0; index < positions.length; index++) {
            if (index > 0) {
                json.append(',');
            }
            json.append('"').append(positions[index]).append('"');
        }
        return json.append("]}").toString();
    }

    private ResultActions updateMember(Tenant tenant, RequestPostProcessor jwt, Object userId, String body)
            throws Exception {
        return mockMvc.perform(in(tenant, memberPath(tenant, userId), jwt, body));
    }

    /** The stored positions of the user's live membership in the tenant's organization, in the order of the list. */
    private List<String> storedPositions(Tenant tenant, Object userId) {
        return jdbcTemplate.queryForList("SELECT omp.position::text FROM shrine.organization_member_positions omp "
                + "JOIN shrine.organization_members om ON om.id = omp.member_id "
                + "WHERE om.organization_id = ?::uuid AND om.user_id = ?::uuid AND om.deleted = FALSE "
                + "ORDER BY omp.position", String.class, tenant.id(), userId.toString());
    }

    @Test
    @DisplayName("An administrator updates the positions; they are stored, returned in list order and audited")
    void updateMember_byAdmin_storesThemReturnsThemInOrderAndAuditsThem() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();

        // Act and Assert: DPO is sent before CISO, the response lists CISO first as the position list does.
        updateMember(tenant, jwtOf(tenant.admin().getUser()), person.getId(), body("DPO", "CISO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(person.getId().toString()))
                .andExpect(jsonPath("$.data.positions[0]").value("CISO"))
                .andExpect(jsonPath("$.data.positions[1]").value("DPO"));

        assertEquals(List.of("CISO", "DPO"), storedPositions(tenant, person.getId()));
        assertEquals(1L, count("SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ?::uuid "
                + "AND action = 'MEMBER_UPDATED' AND new_values -> 'positions' = ?::jsonb", tenant.id(),
                "[\"CISO\", \"DPO\"]"));
    }

    @Test
    @DisplayName("The update leaves the role and the GitHub login as they are")
    void updateMember_keepsTheRoleAndTheGithubLogin() throws Exception {
        // Arrange: an ADMIN whose GitHub login is set.
        Tenant tenant = newTenant();
        User person = tenant.admin().getUser();
        mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/members/" + person.getId()
                        + "/github-login"), jwtOf(tenant.owner().getUser()), "{\"githubLogin\":\"ada-admin\"}"))
                .andExpect(status().isOk());

        // Act and Assert
        updateMember(tenant, jwtOf(tenant.owner().getUser()), person.getId(), body("CISO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("ADMIN"))
                .andExpect(jsonPath("$.data.githubLogin").value("ada-admin"))
                .andExpect(jsonPath("$.data.positions[0]").value("CISO"));
    }

    @Test
    @DisplayName("A new list replaces the stored positions")
    void updateMember_newList_replacesTheOldPositions() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();
        updateMember(tenant, jwtOf(tenant.owner().getUser()), person.getId(), body("CTO", "CISO"))
                .andExpect(status().isOk());

        // Act
        updateMember(tenant, jwtOf(tenant.owner().getUser()), person.getId(), body("INTERNAL_AUDITOR"))
                .andExpect(status().isOk());

        // Assert
        assertEquals(List.of("INTERNAL_AUDITOR"), storedPositions(tenant, person.getId()));
    }

    @Test
    @DisplayName("An empty list clears every position")
    void updateMember_emptyList_clearsThem() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();
        updateMember(tenant, jwtOf(tenant.owner().getUser()), person.getId(), body("CTO"))
                .andExpect(status().isOk());

        // Act
        updateMember(tenant, jwtOf(tenant.owner().getUser()), person.getId(), body())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.positions").isEmpty());

        // Assert
        assertEquals(List.of(), storedPositions(tenant, person.getId()));
    }

    @Test
    @DisplayName("A MEMBER may not update a membership")
    void updateMember_byMember_answers403IncorrectRoleAndStoresNothing() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User person = tenant.admin().getUser();

        // Act and Assert
        updateMember(tenant, jwtOf(tenant.member().getUser()), person.getId(), body("CISO"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"))
                .andExpect(jsonPath("$.error.errorValues.requiredRole").value("ADMIN"));
        assertEquals(List.of(), storedPositions(tenant, person.getId()));
    }

    @Test
    @DisplayName("An agent may not update a membership, whatever role it holds")
    void updateMember_byAgent_answers403AgentActionRefused() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        String token = issueToken(tenant, agentId);
        User person = tenant.member().getUser();

        // Act and Assert
        mockMvc.perform(memberPath(tenant, person.getId())
                        .header("Authorization", "Bearer " + token)
                        .header("X-Organization-ID", tenant.id())
                        .contentType("application/json").content(body("CISO")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                .andExpect(jsonPath("$.error.errorValues.action").value("MEMBER_UPDATE"));
        assertEquals(List.of(), storedPositions(tenant, person.getId()));
    }

    @Test
    @DisplayName("An agent's membership is not updated this way, so it holds no positions")
    void updateMember_ofAnAgent_answers422AgentTargetRefused() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.API, AgentProvider.OPENAI, "KAZAN");

        // Act and Assert
        updateMember(tenant, jwtOf(tenant.owner().getUser()), agentId, body("CISO"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_001"));
        assertEquals(List.of(), storedPositions(tenant, agentId));
    }

    @Test
    @DisplayName("A member of another organization is not found")
    void updateMember_memberOfAnotherOrganization_answers404AndStoresNothing() throws Exception {
        // Arrange
        Tenant first = newTenant();
        Tenant other = newTenant();
        User stranger = other.member().getUser();

        // Act and Assert
        updateMember(first, jwtOf(first.admin().getUser()), stranger.getId(), body("CISO"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ORG_NOT_002"));
        assertEquals(List.of(), storedPositions(other, stranger.getId()));
    }

    @Test
    @DisplayName("A missing list or a repeated position is refused with 422")
    void updateMember_missingOrRepeated_answers422() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();

        // Act and Assert
        for (String body : new String[] {"{}", "{\"positions\":null}", body("CISO", "CISO")}) {
            updateMember(tenant, jwtOf(tenant.owner().getUser()), person.getId(), body)
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.positions").exists());
        }
        assertEquals(List.of(), storedPositions(tenant, person.getId()));
    }

    @Test
    @DisplayName("A value outside the position list is refused with 400")
    void updateMember_unknownPosition_answers400() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();

        // Act and Assert
        updateMember(tenant, jwtOf(tenant.owner().getUser()), person.getId(), body("Head of IT"))
                .andExpect(status().isBadRequest());
        assertEquals(List.of(), storedPositions(tenant, person.getId()));
    }

    @Test
    @DisplayName("The member list shows the positions of this organization in list order")
    void listMembers_showsThePositionsOfThisOrganization() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();
        updateMember(tenant, jwtOf(tenant.owner().getUser()), person.getId(), body("CONSULTANT", "CEO"))
                .andExpect(status().isOk());

        // Act
        String body = mockMvc.perform(in(tenant, get("/organizations/" + tenant.id() + "/members"), jwtOf(person),
                        null))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // Assert
        List<List<String>> positions =
                JsonPath.read(body, "$.data[?(@.userId == '" + person.getId() + "')].positions");
        assertEquals(List.of(List.of("CEO", "CONSULTANT")), positions);
    }
}
