package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import com.jayway.jsonpath.JsonPath;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Who reads and acts on a ticket's agent work in Skills, over HTTP. An ADMIN or OWNER of the organization does,
 * and so does the person who owns the agent, since that owner answers for the agent's work and pays its
 * session usage. A member of the ticket's board who is none of these is refused with 403 GEN_SEC_003 and
 * nothing is queued or ended for them, so being on the board grants nothing here. Another organization
 * never reaches the ticket: under its own header the ticket is unknown (404 SKL_AGW_039), and under this
 * organization's header its people are no members (403).
 *
 * The agent is owned by the tenant's MEMBER, so the ADMIN and the OWNER pass by their role alone.
 */
class TicketAgentWorkAccessIT extends AbstractAgentRunIT {

    private static final String INCORRECT_ROLE = "GEN_SEC_003";
    private static final String TICKET_NOT_FOUND = "SKL_AGW_039";

    private String agentId;
    private String ticketId;
    private String runId;
    private OrganizationMember boardMember;

    @BeforeEach
    void setUpAgentOfTheMember() throws Exception {
        agentId = fireableAgent();
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                personId(), agentId);
        boardMember = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.MEMBER);
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), ownerJwt(tenant),
                        "{\"userId\":\"" + boardMember.getUser().getId() + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().is2xxSuccessful());
        ticketId = createTicket(agentId);
        runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
    }

    private RequestPostProcessor adminJwt() {
        return jwtOf(tenant.admin().getUser());
    }

    private RequestPostProcessor agentOwnerJwt() {
        return jwtOf(tenant.member().getUser());
    }

    private RequestPostProcessor boardMemberJwt() {
        return jwtOf(boardMember.getUser());
    }

    private String runState() {
        return jdbcTemplate.queryForObject("SELECT state::text FROM skills.agent_runs WHERE id = ?::uuid",
                String.class, runId);
    }

    private long runCount() {
        return count("SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?::uuid", ticketId);
    }

    /**
     * The display name of the ticket's agent, which keeps its name as its first name.
     */
    private String agentName() {
        return jdbcTemplate.queryForObject("SELECT first_name FROM shrine.users WHERE id = ?::uuid", String.class,
                agentId);
    }

    private void assertRefusedWithIncorrectRole(Supplier<MockHttpServletRequestBuilder> request, String body)
            throws Exception {
        mockMvc.perform(in(tenant, request.get(), boardMemberJwt(), body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(INCORRECT_ROLE));
    }

    /**
     * An ADMIN, the OWNER and the member who owns the ticket's agent each read the ticket's agent work, with the run,
     * its agent's id and the agent's name.
     */
    @Test
    void getAgentWork_adminOwnerAndAgentOwner_readTheRuns() throws Exception {
        String agentName = agentName();
        for (RequestPostProcessor reader : new RequestPostProcessor[] {adminJwt(), ownerJwt(tenant), agentOwnerJwt()}) {
            mockMvc.perform(in(tenant, get(ticketRunsPath(ticketId)), reader, null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.runs[0].id").value(runId))
                    .andExpect(jsonPath("$.data.runs[0].agentUserId").value(agentId))
                    .andExpect(jsonPath("$.data.runs[0].agentName").value(agentName));
        }
    }

    /**
     * A second agent, owned by the tenant's OWNER, joins the ticket and runs on it after the member's agent. A ticket
     * holds one open run at a time, so the member's run ends first; it keeps the session URL of its fire. Both runs
     * were fired, so both carry that URL.
     */
    private String addRunOfAnAgentTheMemberDoesNotOwn() throws Exception {
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", runId);
        String otherAgentId = fireableAgent();
        assertEquals(2, assign(ticketId, agentId, otherAgentId).getResponse().getStatus() / 100);
        awaitFired(runIdOf(ticketId, otherAgentId));
        return otherAgentId;
    }

    private Map<String, Object> runOfAgent(MvcResult answer, String agent) throws Exception {
        List<Map<String, Object>> found = JsonPath.read(answer.getResponse().getContentAsString(),
                "$.data.runs[?(@.agentUserId=='" + agent + "')]");
        assertEquals(1, found.size());
        return found.get(0);
    }

    private MvcResult readRuns(RequestPostProcessor reader) throws Exception {
        return mockMvc.perform(in(tenant, get(ticketRunsPath(ticketId)), reader, null))
                .andExpect(status().isOk()).andReturn();
    }

    /**
     * The member who owns one agent of the ticket reads the work of both agents, but the session URL, the Skills
     * session id and the waiting state only of the run of the agent the member owns.
     */
    @Test
    void getAgentWork_agentOwnerWhoIsAMember_seesNoSessionOfAnAgentTheyDoNotOwn() throws Exception {
        String otherAgentId = addRunOfAnAgentTheMemberDoesNotOwn();

        MvcResult answer = readRuns(agentOwnerJwt());

        Map<String, Object> ownRun = runOfAgent(answer, agentId);
        assertEquals(SESSION_URL, ownRun.get("sessionUrl"));
        Map<String, Object> foreignRun = runOfAgent(answer, otherAgentId);
        assertNull(foreignRun.get("sessionUrl"));
        assertNull(foreignRun.get("skillsSessionId"));
        assertFalse((Boolean) foreignRun.get("waiting"));
    }

    /**
     * The failure detail is free text the agent's session wrote, so it follows the session URL: the member who owns
     * one agent reads the detail of that agent's run only, and the reason code of both runs; an ADMIN reads the detail
     * of both.
     */
    @Test
    @DisplayName("The failure detail of a run shows only to a reader of its agent's sessions, the reason to all")
    void getAgentWork_failedRuns_showTheDetailOnlyToAReaderOfTheAgentsSessions() throws Exception {
        // Arrange: the ticket has a run of the member's agent and a run of an agent the member does not own, and
        // both failed with a reason code and a free text detail.
        String otherAgentId = addRunOfAnAgentTheMemberDoesNotOwn();
        jdbcTemplate.update("UPDATE skills.agent_runs SET failure_reason = 'VERIFICATION_FAILED', "
                + "failure_detail = 'mvn clean verify failed' WHERE ticket_id = ?::uuid", ticketId);

        // Act: the member who owns one agent and an ADMIN read the ticket's runs.
        MvcResult memberAnswer = readRuns(agentOwnerJwt());
        MvcResult adminAnswer = readRuns(adminJwt());

        // Assert: the member reads the detail of their own agent's run and only the reason of the other run; the
        // ADMIN reads the detail of the other run too.
        Map<String, Object> ownRun = runOfAgent(memberAnswer, agentId);
        assertEquals("mvn clean verify failed", ownRun.get("failureDetail"));
        Map<String, Object> foreignRun = runOfAgent(memberAnswer, otherAgentId);
        assertEquals("VERIFICATION_FAILED", foreignRun.get("failureReason"));
        assertNull(foreignRun.get("failureDetail"));
        assertEquals("mvn clean verify failed", runOfAgent(adminAnswer, otherAgentId).get("failureDetail"));
    }

    /**
     * An ADMIN and the OWNER read the session URL of the run of every agent on the ticket, as before.
     */
    @Test
    void getAgentWork_adminAndOwner_seeTheSessionOfEveryAgentsRun() throws Exception {
        String otherAgentId = addRunOfAnAgentTheMemberDoesNotOwn();

        for (RequestPostProcessor reader : new RequestPostProcessor[] {adminJwt(), ownerJwt(tenant)}) {
            MvcResult answer = readRuns(reader);

            assertEquals(SESSION_URL, runOfAgent(answer, agentId).get("sessionUrl"));
            assertEquals(SESSION_URL, runOfAgent(answer, otherAgentId).get("sessionUrl"));
        }
    }

    /**
     * The member who owns the ticket's agent reads that the caller may not decide a plan, and gets the assigned agent,
     * by id and name, as the only agent the caller may start.
     */
    @Test
    void getAgentWork_agentOwnerWhoIsAMember_getsTheAssignedAgentAsStartable() throws Exception {
        String agentName = agentName();

        mockMvc.perform(in(tenant, get(ticketRunsPath(ticketId)), agentOwnerJwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.callerCanDecide").value(false))
                .andExpect(jsonPath("$.data.startableAgents.length()").value(1))
                .andExpect(jsonPath("$.data.startableAgents[0].id").value(agentId))
                .andExpect(jsonPath("$.data.startableAgents[0].name").value(agentName));
    }

    /**
     * A member of the ticket's board who is neither an ADMIN or OWNER nor the agent's owner is refused the agent work
     * with 403 GEN_SEC_003, since being on the board grants nothing here.
     */
    @Test
    void getAgentWork_boardMemberWhoIsNeitherAdminNorAgentOwner_isRefused() throws Exception {
        assertRefusedWithIncorrectRole(() -> get(ticketRunsPath(ticketId)), null);
    }

    /**
     * The OWNER of another organization never reads the ticket's agent work: under that organization's header the
     * ticket is unknown (404 SKL_AGW_039), and under the ticket's organization header the caller is refused (403).
     */
    @Test
    void getAgentWork_ownerOfAnotherOrganization_neverReachesTheTicket() throws Exception {
        Tenant other = newTenant();

        mockMvc.perform(in(other, get(ticketRunsPath(ticketId)), ownerJwt(other), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(TICKET_NOT_FOUND));
        mockMvc.perform(in(tenant, get(ticketRunsPath(ticketId)), ownerJwt(other), null))
                .andExpect(status().isForbidden());
    }

    /**
     * A board member who is neither an ADMIN or OWNER nor the agent's owner is refused a cancel of the run with 403
     * GEN_SEC_003, and the run stays QUEUED.
     */
    @Test
    void cancelRun_boardMemberWhoIsNeitherAdminNorAgentOwner_isRefusedAndTheRunStaysOpen() throws Exception {
        assertRefusedWithIncorrectRole(() -> post(ticketRunsPath(ticketId) + "/" + runId + "/cancel"), null);

        assertEquals("QUEUED", runState());
    }

    /**
     * The OWNER of another organization who cancels the run under that organization's header gets 404 SKL_AGW_039, and
     * the run stays QUEUED.
     */
    @Test
    void cancelRun_ownerOfAnotherOrganization_isNotFoundAndTheRunStaysOpen() throws Exception {
        Tenant other = newTenant();

        mockMvc.perform(in(other, post(ticketRunsPath(ticketId) + "/" + runId + "/cancel"), ownerJwt(other), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(TICKET_NOT_FOUND));

        assertEquals("QUEUED", runState());
    }

    /**
     * The member who owns the ticket's agent cancels its run, since that owner answers for the agent's work: the answer
     * and the stored run are both CANCELLED.
     */
    @Test
    void cancelRun_agentOwnerWhoIsAMember_cancelsTheRun() throws Exception {
        mockMvc.perform(in(tenant, post(ticketRunsPath(ticketId) + "/" + runId + "/cancel"), agentOwnerJwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("CANCELLED"));

        assertEquals("CANCELLED", runState());
    }

    /**
     * An ADMIN who owns no agent cancels the run by role alone: the answer and the stored run are both CANCELLED.
     */
    @Test
    void cancelRun_adminWhoOwnsNoAgent_cancelsTheRun() throws Exception {
        mockMvc.perform(in(tenant, post(ticketRunsPath(ticketId) + "/" + runId + "/cancel"), adminJwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("CANCELLED"));

        assertEquals("CANCELLED", runState());
    }

    /**
     * After the OWNER cancels the run, a board member who is neither an ADMIN or OWNER nor the agent's owner is refused
     * a retry with 403 GEN_SEC_003, and the ticket keeps its single run.
     */
    @Test
    void retryRun_boardMemberWhoIsNeitherAdminNorAgentOwner_isRefusedAndQueuesNothing() throws Exception {
        mockMvc.perform(in(tenant, post(ticketRunsPath(ticketId) + "/" + runId + "/cancel"), ownerJwt(tenant), null))
                .andExpect(status().isOk());

        assertRefusedWithIncorrectRole(() -> post(ticketRunsPath(ticketId) + "/retry"), null);

        assertEquals(1L, runCount());
    }

    /**
     * After the OWNER cancels the run, the member who owns the ticket's agent retries it: a new PLAN run of the same
     * agent is created (201) with the agent's name, and the ticket has two runs.
     */
    @Test
    void retryRun_agentOwnerWhoIsAMember_queuesTheRunAgain() throws Exception {
        mockMvc.perform(in(tenant, post(ticketRunsPath(ticketId) + "/" + runId + "/cancel"), ownerJwt(tenant), null))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenant, post(ticketRunsPath(ticketId) + "/retry"), agentOwnerJwt(), null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("PLAN"))
                .andExpect(jsonPath("$.data.agentUserId").value(agentId))
                .andExpect(jsonPath("$.data.agentName").value(agentName()));

        assertEquals(2L, runCount());
    }

    /**
     * A board member who is neither an ADMIN or OWNER nor the agent's owner is refused a plan run start with 403
     * GEN_SEC_003 rather than the conflict of the ticket's open run, so the role check comes before the ticket's state,
     * and no run is added.
     */
    @Test
    void startPlanRun_boardMemberWhoIsNeitherAdminNorAgentOwner_isRefusedBeforeTheTicketsStateIsChecked()
            throws Exception {
        assertRefusedWithIncorrectRole(() -> post(ticketRunsPath(ticketId) + "/start"),
                "{\"agentUserId\":\"" + agentId + "\"}");

        assertEquals(1L, runCount());
    }
}
