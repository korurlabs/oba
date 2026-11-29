package com.korur.oba.shrine.agent.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 4. Internal
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * The owner of an agent against the real schema: a ROUTINE agent is created and changed only with an owner
 * who is an ACTIVE person of its own organization, and the owner is stored and returned.
 */
class AgentOwnerIT extends AbstractAgentIT {

    private static String agentsPath(Tenant tenant) {
        return "/organizations/" + tenant.id() + "/agents";
    }

    private static String updateBody(String name, String ownerUserId) {
        String owner = ownerUserId == null ? "null" : "\"" + ownerUserId + "\"";
        return "{\"name\":\"" + name + "\",\"role\":\"SALES_ENGINEER\",\"apps\":[\"KAZAN\"],\"ownerUserId\":" + owner
                + "}";
    }

    private long agentsNamed(Tenant tenant, String name) {
        return count("SELECT count(*) FROM shrine.users WHERE kind = 'AGENT' AND agent_organization_id = ?::uuid "
                + "AND first_name = ?", tenant.id(), name);
    }

    @Test
    void createRoutineAgent_activeMemberAsOwner_storesAndReturnsTheOwner() throws Exception {
        Tenant tenant = newTenant();
        String ownerId = tenant.member().getUser().getId().toString();

        String agentId = read(mockMvc.perform(in(tenant, post(agentsPath(tenant)), ownerJwt(tenant),
                        createBody(uniqueAgentName(), "ROUTINE", "ANTHROPIC", "\"KAZAN\"", ownerId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.ownerUserId").value(ownerId))
                .andReturn(), "$.data.id");

        assertEquals(1L, count("SELECT count(*) FROM shrine.users WHERE id = ?::uuid AND agent_owner_user_id = ?::uuid",
                agentId, ownerId));
    }

    @Test
    void createRoutineAgent_withoutOwner_answers422OwnerInvalidAndCreatesNothing() throws Exception {
        Tenant tenant = newTenant();
        String name = uniqueAgentName();

        mockMvc.perform(in(tenant, post(agentsPath(tenant)), ownerJwt(tenant),
                        createBody(name, "ROUTINE", "ANTHROPIC", "\"KAZAN\"")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_004"));

        assertEquals(0L, agentsNamed(tenant, name));
    }

    @Test
    void createRoutineAgent_ownerOfAnotherOrganization_answers422OwnerInvalid() throws Exception {
        Tenant tenant = newTenant();
        String strangerId = newTenant().owner().getUser().getId().toString();
        String name = uniqueAgentName();

        mockMvc.perform(in(tenant, post(agentsPath(tenant)), ownerJwt(tenant),
                        createBody(name, "ROUTINE", "ANTHROPIC", "\"KAZAN\"", strangerId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_004"));

        assertEquals(0L, agentsNamed(tenant, name));
    }

    @Test
    void createRoutineAgent_disabledMemberAsOwner_answers422OwnerInvalid() throws Exception {
        Tenant tenant = newTenant();
        User disabled = createUser();
        createMember(tenant.organization(), disabled, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.DISABLED);

        mockMvc.perform(in(tenant, post(agentsPath(tenant)), ownerJwt(tenant),
                        createBody(uniqueAgentName(), "ROUTINE", "ANTHROPIC", "\"KAZAN\"", disabled.getId().toString())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_004"));
    }

    @Test
    void createRoutineAgent_agentAsOwner_answers422OwnerInvalid() throws Exception {
        Tenant tenant = newTenant();
        String otherAgentId = createAgent(tenant, uniqueAgentName(), AgentFlow.API, AgentProvider.OPENAI, "KAZAN");

        mockMvc.perform(in(tenant, post(agentsPath(tenant)), ownerJwt(tenant),
                        createBody(uniqueAgentName(), "ROUTINE", "ANTHROPIC", "\"KAZAN\"", otherAgentId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_004"));
    }

    @Test
    void createApiAgent_withoutOwner_succeedsWithoutOwner() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, post(agentsPath(tenant)), ownerJwt(tenant),
                        createBody(uniqueAgentName(), "API", "OPENAI", "\"KAZAN\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.ownerUserId").doesNotExist());
    }

    @Test
    void updateRoutineAgent_withoutOwner_answers422AndKeepsTheAgent() throws Exception {
        Tenant tenant = newTenant();
        String name = uniqueAgentName();
        String agentId = createAgent(tenant, name, AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");

        mockMvc.perform(in(tenant, put(agentsPath(tenant) + "/" + agentId), ownerJwt(tenant),
                        updateBody(uniqueAgentName(), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_004"));

        assertEquals(1L, agentsNamed(tenant, name));
    }

    @Test
    void updateRoutineAgent_ownerOfAnotherOrganization_answers422AndKeepsTheAgent() throws Exception {
        Tenant tenant = newTenant();
        String name = uniqueAgentName();
        String agentId = createAgent(tenant, name, AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        String strangerId = newTenant().owner().getUser().getId().toString();

        mockMvc.perform(in(tenant, put(agentsPath(tenant) + "/" + agentId), ownerJwt(tenant),
                        updateBody(uniqueAgentName(), strangerId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_004"));

        assertEquals(1L, agentsNamed(tenant, name));
        assertEquals(1L, count("SELECT count(*) FROM shrine.users WHERE id = ?::uuid AND agent_owner_user_id IS NULL",
                agentId));
    }

    @Test
    void updateRoutineAgent_newOwner_storesTheOwnerAndAuditsIt() throws Exception {
        Tenant tenant = newTenant();
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        String ownerId = tenant.admin().getUser().getId().toString();

        mockMvc.perform(in(tenant, put(agentsPath(tenant) + "/" + agentId), ownerJwt(tenant),
                        updateBody(uniqueAgentName(), ownerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ownerUserId").value(ownerId));

        assertEquals(1L, count("SELECT count(*) FROM shrine.users WHERE id = ?::uuid AND agent_owner_user_id = ?::uuid",
                agentId, ownerId));
        assertEquals(1L, count("SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ?::uuid "
                + "AND action = 'AGENT_UPDATED' AND new_values ->> 'ownerUserId' = ?", tenant.id(), ownerId));
    }
}
