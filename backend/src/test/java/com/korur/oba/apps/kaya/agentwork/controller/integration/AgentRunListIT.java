package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The runs list of an organization, over HTTP. An ADMIN or OWNER reads every run of the organization; a
 * member reads the runs of the agents they own and is refused with 403 GEN_SEC_003 when they own none; an
 * agent's own credentials are refused. The list is newest first, narrowed by agent, state and kind, and paged.
 *
 * The tenant's MEMBER owns one agent and its OWNER the other, and each agent has one queued plan run.
 */
class AgentRunListIT extends AbstractAgentRunIT {

    private static final String RUNS = "/kaya/runs";
    private static final String INCORRECT_ROLE = "GEN_SEC_003";
    private static final String INVALID_VALUE = "GEN_VAL_001";

    private String memberAgentId;
    private String ownerAgentId;
    private String memberRunId;
    private String ownerRunId;
    private String memberTicketId;
    private String ownerTicketId;
    private String memberTicketKey;

    @BeforeEach
    void setUpTwoAgentsWithARunEach() throws Exception {
        memberAgentId = fireableAgent();
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                personId(), memberAgentId);
        ownerAgentId = fireableAgent();
        memberTicketId = createTicket(memberAgentId);
        memberRunId = runIdOf(memberTicketId, memberAgentId);
        awaitFired(memberRunId);
        ownerTicketId = createTicket(ownerAgentId);
        ownerRunId = runIdOf(ownerTicketId, ownerAgentId);
        awaitFired(ownerRunId);
        memberTicketKey = jdbcTemplate.queryForObject("SELECT key FROM kazan.tickets WHERE id = ?::uuid",
                String.class, memberTicketId);
    }

    private RequestPostProcessor agentOwnerJwt() {
        return jwtOf(tenant.member().getUser());
    }

    @Test
    void getRuns_adminAndOwner_readEveryRunNewestFirst() throws Exception {
        for (RequestPostProcessor reader : new RequestPostProcessor[] {jwtOf(tenant.admin().getUser()),
                ownerJwt(tenant)}) {
            mockMvc.perform(in(tenant, get(RUNS), reader, null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].id").value(ownerRunId))
                    .andExpect(jsonPath("$.data[1].id").value(memberRunId))
                    .andExpect(jsonPath("$.pagination.totalElements").value(2));
        }
    }

    @Test
    void getRuns_row_namesTheAgentTicketAndBoard() throws Exception {
        String agentName = jdbcTemplate.queryForObject("SELECT first_name FROM shrine.users WHERE id = ?::uuid",
                String.class, memberAgentId);

        mockMvc.perform(in(tenant, get(RUNS).param("agentUserId", memberAgentId), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(memberRunId))
                .andExpect(jsonPath("$.data[0].kind").value("PLAN"))
                .andExpect(jsonPath("$.data[0].state").value("QUEUED"))
                .andExpect(jsonPath("$.data[0].agentUserId").value(memberAgentId))
                .andExpect(jsonPath("$.data[0].agentName").value(agentName))
                .andExpect(jsonPath("$.data[0].ticketId").value(memberTicketId))
                .andExpect(jsonPath("$.data[0].ticketKey").value(memberTicketKey))
                .andExpect(jsonPath("$.data[0].boardId").value(boardId))
                .andExpect(jsonPath("$.data[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$.data[0].startedAt").doesNotExist())
                .andExpect(jsonPath("$.data[0].finishedAt").doesNotExist())
                .andExpect(jsonPath("$.data[0].kayaSessionId").doesNotExist())
                .andExpect(jsonPath("$.data[0].waiting").value(false))
                .andExpect(jsonPath("$.data[0].pullRequestUrl").doesNotExist());
    }

    @Test
    void getRuns_memberWhoOwnsAnAgent_readsOnlyThatAgentsRuns() throws Exception {
        mockMvc.perform(in(tenant, get(RUNS), agentOwnerJwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(memberRunId))
                .andExpect(jsonPath("$.pagination.totalElements").value(1));
    }

    @Test
    void getRuns_memberFilteringOnAnAgentTheyDoNotOwn_getsAnEmptyPage() throws Exception {
        mockMvc.perform(in(tenant, get(RUNS).param("agentUserId", ownerAgentId), agentOwnerJwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0))
                .andExpect(jsonPath("$.pagination.totalElements").value(0));
    }

    @Test
    void getRuns_memberWhoOwnsNoAgent_isRefused() throws Exception {
        OrganizationMember member = createActiveMember(tenant.organization(), tenant.domain(),
                OrganizationMemberRole.MEMBER);

        mockMvc.perform(in(tenant, get(RUNS), jwtOf(member.getUser()), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(INCORRECT_ROLE));
    }

    @Test
    void getRuns_agentsOwnCredentials_areRefused() throws Exception {
        assertRefusedToAgentCredentials(issueToken(tenant, ownerAgentId), issueMachineToken(ownerAgentId),
                () -> get(RUNS), null);
    }

    @Test
    void getRuns_ownerOfAnotherOrganization_neverSeesTheRuns() throws Exception {
        Tenant other = newTenant();

        mockMvc.perform(in(other, get(RUNS), ownerJwt(other), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, get(RUNS), ownerJwt(other), null))
                .andExpect(status().isForbidden());
    }

    @Test
    void getRuns_stateAndKindFilters_narrowTheList() throws Exception {
        mockMvc.perform(in(tenant, post(ticketRunsPath(ownerTicketId) + "/" + ownerRunId + "/cancel"),
                        ownerJwt(tenant), null))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenant, get(RUNS).param("state", "QUEUED"), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(memberRunId));
        mockMvc.perform(in(tenant, get(RUNS).param("state", "CANCELLED"), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(ownerRunId))
                .andExpect(jsonPath("$.data[0].finishedAt").isNotEmpty());
        mockMvc.perform(in(tenant, get(RUNS).param("kind", "PLAN"), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
        mockMvc.perform(in(tenant, get(RUNS).param("kind", "BUILD"), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void getRuns_unknownStateOrAmountOutOfRange_isRejected() throws Exception {
        mockMvc.perform(in(tenant, get(RUNS).param("state", "SLEEPING"), ownerJwt(tenant), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
        mockMvc.perform(in(tenant, get(RUNS).param("amount", "51"), ownerJwt(tenant), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
    }

    @Test
    void getRuns_paged_servesOneRunPerPageNewestFirst() throws Exception {
        mockMvc.perform(in(tenant, get(RUNS).param("amount", "1"), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(ownerRunId))
                .andExpect(jsonPath("$.pagination.totalElements").value(2))
                .andExpect(jsonPath("$.pagination.totalPages").value(2))
                .andExpect(jsonPath("$.pagination.currentPage").value(1));
        mockMvc.perform(in(tenant, get(RUNS).param("amount", "1").param("page", "2"), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(memberRunId))
                .andExpect(jsonPath("$.pagination.last").value(true));
    }
}
