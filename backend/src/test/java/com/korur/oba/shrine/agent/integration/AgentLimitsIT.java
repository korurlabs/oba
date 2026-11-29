package com.korur.oba.shrine.agent.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 4. Internal
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An agent stays a MEMBER without the rights of the higher roles: no path raises it to ADMIN or OWNER,
 * neither a person's role change, invitation or new board nor the agent's own new board, and its token
 * is refused with 429 once it spends its per-minute request budget, told in Retry-After how long until
 * the budget is whole again.
 */
class AgentLimitsIT extends AbstractAgentIT {

    private static final String AGENT_ACTION_REFUSED = "AGT_SEC_002";
    private static final String AGENT_RATE_LIMITED = "AGT_SEC_003";
    private static final String AGENT_TARGET_REFUSED = "AGT_VAL_001";
    private static final int AGENT_REQUESTS_PER_MINUTE = 120;
    private static final long AGENT_RATE_WINDOW_SECONDS = 60;

    private static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder builder, String token) {
        return builder.header("Authorization", "Bearer " + token);
    }

    private String routineAgent(Tenant tenant) {
        return createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
    }

    private static String boardPrefix() {
        return "L" + uniqueSuffix().substring(0, 8).toUpperCase();
    }

    private static String boardBody(String prefix, String members) {
        return "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\""
                + (members == null ? "" : ",\"members\":[" + members + "]") + "}";
    }

    private long boardsWithPrefix(String prefix) {
        return count("SELECT count(*) FROM kazan.boards WHERE prefix = ?", prefix);
    }

    @Test
    void changeRole_agentToAdmin_answers422AndKeepsItAMember() throws Exception {
        Tenant tenant = newTenant();
        String agentId = routineAgent(tenant);

        mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/members/" + agentId + "/role"),
                        ownerJwt(tenant), "{\"role\":\"ADMIN\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(AGENT_TARGET_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value("MEMBER_ROLE"));

        assertEquals(1L, count("SELECT count(*) FROM shrine.organization_members WHERE organization_id = ?::uuid "
                + "AND user_id = ?::uuid AND role = 'MEMBER'", tenant.id(), agentId));
    }

    @Test
    void invite_agentOfAnotherOrganizationAsAdmin_answers422AndInvitesNobody() throws Exception {
        Tenant home = newTenant();
        Tenant other = newTenant();
        String agentEmail = jdbcTemplate.queryForObject("SELECT email FROM shrine.users WHERE id = ?::uuid",
                String.class, routineAgent(home));

        mockMvc.perform(in(other, post("/invitations"), ownerJwt(other),
                        "{\"email\":\"" + agentEmail + "\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(AGENT_TARGET_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value("INVITATION_CREATE"));

        assertEquals(0L, count("SELECT count(*) FROM shrine.user_invitations WHERE email = ?", agentEmail));
    }

    @Test
    void createBoard_agentAsAdminInitialMember_answers422AndCreatesNoBoard() throws Exception {
        Tenant tenant = newTenant();
        String agentId = routineAgent(tenant);
        String prefix = boardPrefix();

        mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        boardBody(prefix, "{\"userId\":\"" + agentId + "\",\"role\":\"ADMIN\"}")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(AGENT_TARGET_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value("BOARD_ROLE"));

        assertEquals(0L, boardsWithPrefix(prefix));
    }

    @Test
    void createBoard_agentAsMemberInitialMember_addsItAsAMember() throws Exception {
        Tenant tenant = newTenant();
        String agentId = routineAgent(tenant);
        String prefix = boardPrefix();

        String boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        boardBody(prefix, "{\"userId\":\"" + agentId + "\",\"role\":\"MEMBER\"}")))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");

        assertEquals(1L, count("SELECT count(*) FROM kazan.board_members WHERE board_id = ?::uuid "
                + "AND user_id = ?::uuid AND role = 'MEMBER'", boardId, agentId));
    }

    @Test
    void agentToken_createsBoard_answers403AgentActionRefusedAndCreatesNoBoard() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));
        String prefix = boardPrefix();

        mockMvc.perform(bearer(post("/kazan/boards"), token)
                        .header("X-Organization-ID", tenant.id())
                        .contentType("application/json").content(boardBody(prefix, null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value("BOARD_CREATE"));

        assertEquals(0L, boardsWithPrefix(prefix));
    }

    @Test
    void agentToken_createsOrganization_isRefusedAndCreatesNone() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));
        String name = "Agent org " + uniqueSuffix();

        mockMvc.perform(bearer(post("/organizations"), token)
                        .contentType("application/json").content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isForbidden());

        assertEquals(0L, count("SELECT count(*) FROM shrine.organizations WHERE name = ?", name));
    }

    @Test
    void agentToken_overItsRequestBudget_answers429WithTheLimitAndRetryAfter() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));

        for (int sent = 1; sent <= AGENT_REQUESTS_PER_MINUTE; sent++) {
            mockMvc.perform(bearer(get("/users/me"), token)).andExpect(status().isOk());
        }
        MvcResult refused = mockMvc.perform(bearer(get("/users/me"), token))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value(AGENT_RATE_LIMITED))
                .andExpect(jsonPath("$.error.errorValues.limit").value(AGENT_REQUESTS_PER_MINUTE))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andReturn();

        // The seconds left in the token's window: at least one, at most the whole window.
        long retryAfter = Long.parseLong(refused.getResponse().getHeader(HttpHeaders.RETRY_AFTER));
        assertTrue(retryAfter >= 1 && retryAfter <= AGENT_RATE_WINDOW_SECONDS, "Retry-After " + retryAfter);
    }

    @Test
    void agentToken_budgetIsPerTokenSoAnotherAgentIsNotAffected() throws Exception {
        Tenant tenant = newTenant();
        String busy = issueToken(tenant, routineAgent(tenant));
        String quiet = issueToken(tenant, routineAgent(tenant));
        for (int sent = 1; sent <= AGENT_REQUESTS_PER_MINUTE + 1; sent++) {
            mockMvc.perform(bearer(get("/users/me"), busy));
        }

        mockMvc.perform(bearer(get("/users/me"), busy)).andExpect(status().isTooManyRequests());
        mockMvc.perform(bearer(get("/users/me"), quiet)).andExpect(status().isOk());
    }
}
