package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.RequestStatements;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    private static final String RUNS = "/skills/runs";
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

    /**
     * The ADMIN and the OWNER each read both runs of the organization, the newer run of the OWNER's agent first, with a
     * total of 2.
     */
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

    /**
     * Filtered on the MEMBER's agent, the row is the queued PLAN run with its agent's id and name, its ticket's id and
     * key, the board and a creation time, and it has no start, finish, Skills session or pull request and does not wait.
     */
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
                .andExpect(jsonPath("$.data[0].skillsSessionId").doesNotExist())
                .andExpect(jsonPath("$.data[0].waiting").value(false))
                .andExpect(jsonPath("$.data[0].pullRequestUrl").doesNotExist())
                .andExpect(jsonPath("$.data[0].ticketTitle").value(ticketTitle(memberTicketId)))
                .andExpect(jsonPath("$.data[0].failureReason").doesNotExist())
                .andExpect(jsonPath("$.data[0].pullRequestNumber").doesNotExist())
                .andExpect(jsonPath("$.data[0].pullRequestState").doesNotExist())
                .andExpect(jsonPath("$.data[0].pullRequestCiState").doesNotExist());
    }

    private String ticketTitle(String ticketId) {
        return jdbcTemplate.queryForObject("SELECT title FROM kazan.tickets WHERE id = ?::uuid", String.class,
                ticketId);
    }

    /**
     * A run that failed shows its reason code in the list, but never the free text detail its session gave, which
     * only the ticket's runs show to a reader of that session.
     */
    @Test
    @DisplayName("A failed run in the list shows its reason code but not the detail its session gave")
    void getRuns_failedRun_showsTheReasonButNotTheDetail() throws Exception {
        // Arrange: the member's agent run failed with a reason code and a free text detail.
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'FAILED'::skills_agent_run_state_enum, "
                + "failure_reason = 'VERIFICATION_FAILED', failure_detail = 'mvn clean verify failed', "
                + "finished_at = now() WHERE id = ?::uuid", memberRunId);

        // Act: the OWNER lists the runs of that agent.
        ResultActions list = mockMvc.perform(in(tenant, get(RUNS).param("agentUserId", memberAgentId),
                ownerJwt(tenant), null));

        // Assert: the row has the reason code and no detail.
        list.andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(memberRunId))
                .andExpect(jsonPath("$.data[0].state").value("FAILED"))
                .andExpect(jsonPath("$.data[0].failureReason").value("VERIFICATION_FAILED"))
                .andExpect(jsonPath("$.data[0].failureDetail").doesNotExist());
    }

    /**
     * The MEMBER who owns one agent reads only that agent's run, with a total of 1, and not the run of the OWNER's
     * agent.
     */
    @Test
    void getRuns_memberWhoOwnsAnAgent_readsOnlyThatAgentsRuns() throws Exception {
        mockMvc.perform(in(tenant, get(RUNS), agentOwnerJwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(memberRunId))
                .andExpect(jsonPath("$.pagination.totalElements").value(1));
    }

    /**
     * The MEMBER filtering on the OWNER's agent gets an empty page with a total of 0.
     */
    @Test
    void getRuns_memberFilteringOnAnAgentTheyDoNotOwn_getsAnEmptyPage() throws Exception {
        mockMvc.perform(in(tenant, get(RUNS).param("agentUserId", ownerAgentId), agentOwnerJwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0))
                .andExpect(jsonPath("$.pagination.totalElements").value(0));
    }

    /**
     * A MEMBER who owns no agent is refused with 403 GEN_SEC_003.
     */
    @Test
    void getRuns_memberWhoOwnsNoAgent_isRefused() throws Exception {
        OrganizationMember member = createActiveMember(tenant.organization(), tenant.domain(),
                OrganizationMemberRole.MEMBER);

        mockMvc.perform(in(tenant, get(RUNS), jwtOf(member.getUser()), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(INCORRECT_ROLE));
    }

    /**
     * The agent's token is refused with 403 and its machine token with 401, so an agent never reads the organization's
     * runs.
     */
    @Test
    void getRuns_agentsOwnCredentials_areRefused() throws Exception {
        assertRefusedToAgentCredentials(issueToken(tenant, ownerAgentId), issueMachineToken(ownerAgentId),
                () -> get(RUNS), null);
    }

    /**
     * The OWNER of another organization gets an empty list in their own organization and is refused with 403 in the
     * tenant's organization.
     */
    @Test
    void getRuns_ownerOfAnotherOrganization_neverSeesTheRuns() throws Exception {
        Tenant other = newTenant();

        mockMvc.perform(in(other, get(RUNS), ownerJwt(other), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, get(RUNS), ownerJwt(other), null))
                .andExpect(status().isForbidden());
    }

    /**
     * After the OWNER's run is cancelled, the QUEUED filter returns only the MEMBER's run, the CANCELLED filter only
     * the OWNER's run with its finish time, the PLAN filter both runs and the BUILD filter none.
     */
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
    @DisplayName("An ADMIN sees a duty run in the list with kind DUTY and no ticket")
    void dutyRun_isListedWithoutATicket() throws Exception {
        // Arrange: an agent has a queued duty run, stored after the plan runs of both agents.
        String dutyRunId = insertDutyRun(memberAgentId, AgentRunState.QUEUED);

        // Act: the ADMIN lists the runs of the organization.
        ResultActions list = mockMvc.perform(in(tenant, get(RUNS), jwtOf(tenant.admin().getUser()), null));

        // Assert
        // All three runs are listed, and the duty run is the newest.
        list.andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].id").value(dutyRunId))
                .andExpect(jsonPath("$.data[0].kind").value("DUTY"))
                .andExpect(jsonPath("$.data[0].agentUserId").value(memberAgentId));
        // Its row names no ticket, no board and no title.
        list.andExpect(jsonPath("$.data[0].ticketId").doesNotExist())
                .andExpect(jsonPath("$.data[0].ticketKey").doesNotExist())
                .andExpect(jsonPath("$.data[0].boardId").doesNotExist())
                .andExpect(jsonPath("$.data[0].ticketTitle").doesNotExist());
    }

    @Test
    @DisplayName("The DUTY filter lists only the duty run, not the runs on tickets")
    void dutyFilter_listsOnlyTheDutyRun() throws Exception {
        // Arrange: an agent has a queued duty run next to the plan runs of both agents.
        String dutyRunId = insertDutyRun(memberAgentId, AgentRunState.QUEUED);

        // Act: the ADMIN lists the runs of kind DUTY.
        ResultActions list = mockMvc.perform(in(tenant, get(RUNS).param("kind", "DUTY"),
                jwtOf(tenant.admin().getUser()), null));

        // Assert: the duty run is the only row.
        list.andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(dutyRunId))
                .andExpect(jsonPath("$.pagination.totalElements").value(1));
    }

    /**
     * An unknown state and an amount of 51 are each rejected with 422 GEN_VAL_001.
     */
    @Test
    void getRuns_unknownStateOrAmountOutOfRange_isRejected() throws Exception {
        mockMvc.perform(in(tenant, get(RUNS).param("state", "SLEEPING"), ownerJwt(tenant), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
        mockMvc.perform(in(tenant, get(RUNS).param("amount", "51"), ownerJwt(tenant), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
    }

    /**
     * With an amount of 1, the first page serves the newer run of the OWNER's agent and reports 2 runs on 2 pages, and
     * the second page serves the MEMBER's run and is the last.
     */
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

    /**
     * Stores a finished build run of the agent on the ticket, newer than the runs stored before it.
     */
    private void insertFinishedBuild(String ticketId, String agentId) {
        jdbcTemplate.update("""
                INSERT INTO skills.agent_runs (kind, state, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                             finished_at)
                VALUES ('BUILD'::skills_agent_run_kind_enum, 'SUCCEEDED'::skills_agent_run_state_enum, ?::uuid, ?::uuid,
                        ?::uuid, ?::uuid, now())
                """, tenant.organization().getId().toString(), ticketId, agentId, personId());
    }

    /**
     * Lists the first page of the given size as the OWNER and counts the SQL statements the listing ran.
     */
    private long countStatementsOfListing(int amount) throws Exception {
        // Only the listing's own statements count, not those of a scheduled job that runs beside it.
        return RequestStatements.ranBy(() ->
            mockMvc.perform(in(tenant, get(RUNS).param("amount", String.valueOf(amount)).param("page", "1"),
                            ownerJwt(tenant), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(amount))).size();
    }

    /**
     * A row names its agent, its ticket, its Skills session and the pull request it opened, so these are read for the
     * whole page at once, never one run at a time.
     */
    @Test
    @DisplayName("A page of 2 and a page of 5 runs of two agents run the same number of statements")
    void getRuns_pageOfTwoAndPageOfFive_runTheSameNumberOfStatements() throws Exception {
        // Arrange: five finished builds alternating between the two agents and their tickets.
        for (int index = 0; index < 5; index++) {
            if (index % 2 == 0) {
                insertFinishedBuild(memberTicketId, memberAgentId);
            } else {
                insertFinishedBuild(ownerTicketId, ownerAgentId);
            }
        }
        // The first call warms the plan caches and the connection pool, as a running server has.
        countStatementsOfListing(2);

        // Act: the OWNER lists a page of 2 and a page of 5 runs.
        long statementsForTwo = countStatementsOfListing(2);
        long statementsForFive = countStatementsOfListing(5);

        // Assert: the larger page runs no more statements.
        assertEquals(statementsForTwo, statementsForFive, "statements for 5 vs 2 runs");
    }
}
