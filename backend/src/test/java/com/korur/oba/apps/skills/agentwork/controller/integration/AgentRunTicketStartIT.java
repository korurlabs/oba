package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Proves over HTTP and on PostgreSQL that only the session of an agent's own running duty run starts work on a ticket,
 * and that the plan of that ticket is held to the repository of the duty.
 *
 * Bigger picture:
 * A started ticket spends agent sessions and leads to a change in a repository, so each refusal is followed by a look
 * at the ticket, which must have no assignee, run or comment. In every test the duty may start a ticket and the agent
 * made one that may be started, so only the rule the test is about can refuse the call.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("Starting work on a ticket from a duty run over HTTP")
class AgentRunTicketStartIT extends AbstractAgentRunIT {

    @Autowired
    private GithubClient githubClient;

    private UUID agentUserId;
    private String machineToken;
    private UUID organizationId;
    private UUID dutyId;
    private UUID dutyRunId;
    private UUID ticketId;

    @BeforeEach
    void setUpRunningDutyRunWithATicket() throws Exception {
        String agentId = fireableAgent();
        agentUserId = UUID.fromString(agentId);
        machineToken = issueMachineToken(agentId);
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(agentId);
        DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, dutyId, 1);
        dutyRunId = aRunningDutyRun(organizationId, dutyId, agentUserId);
        UUID agentBoardId = UUID.fromString(boardId);
        addAgentToBoard(agentBoardId, agentUserId);
        ticketId = aTicketOf(agentUserId, agentBoardId);
    }

    // The route on which the given duty run starts a ticket.
    private static String ticketStartsPath(UUID runId) {
        return AGENT_RUNS + runId + "/ticket-starts";
    }

    // The body that names the ticket of the test.
    private String ticketBody() {
        return "{\"ticketId\":\"" + ticketId + "\"}";
    }

    // Asks to start the ticket of the test as a session does, with the given machine token.
    private ResultActions startTicket(String token, UUID runId) throws Exception {
        return mockMvc.perform(asAgent(token, post(ticketStartsPath(runId)), ticketBody()));
    }

    @Nested
    @DisplayName("Starting work on a ticket")
    class StartTicket {

        @Test
        @DisplayName("A running duty run starts its ticket: 201 without data, the agent on it, one plan run queued")
        void ownRunningDutyRun_putsTheAgentOnTheTicketAndQueuesAPlanRun() throws Exception {
            // Act: the session of the duty run starts the ticket the agent made.
            ResultActions answer = startTicket(machineToken, dutyRunId);

            // Assert
            // The session is told that the ticket was started, and gets nothing back.
            answer.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").doesNotExist());
            // The agent is the only assignee of the ticket.
            assertThat(assignees(ticketId)).containsExactly(agentUserId);
            // The ticket has one run: a queued plan run of the agent that names the duty.
            List<UUID> ticketRuns = runs(ticketId);
            assertThat(ticketRuns).hasSize(1);
            Map<String, Object> planRun = jdbcTemplate.queryForMap("SELECT kind::text AS kind, state::text AS state, "
                    + "agent_user_id, started_by_duty_id FROM skills.agent_runs WHERE id = ?", ticketRuns.getFirst());
            assertThat(planRun)
                    .containsEntry("kind", "PLAN")
                    .containsEntry("state", "QUEUED")
                    .containsEntry("agent_user_id", agentUserId)
                    .containsEntry("started_by_duty_id", dutyId);
            // The agent is fired for it, which must end before the vendor's stand-in is reset after the test.
            awaitFired(ticketRuns.getFirst().toString());
        }

        @Test
        @DisplayName("Another agent of the organization cannot start a ticket through the run: 403 SKL_AGW_001")
        void runOfAnotherAgent_isForbiddenAndStartsNothing() throws Exception {
            // Arrange: the organization has a second agent with a machine of its own.
            String otherMachineToken = issueMachineToken(fireableAgent());

            // Act: the session of the second agent names the run of the first.
            ResultActions answer = startTicket(otherMachineToken, dutyRunId);

            // Assert: the call is forbidden, and the ticket is as it was.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("SKL_AGW_001"));
            assertNothingStarted(ticketId);
        }

        @Test
        @DisplayName("The sign-in of the agent's owner is no machine token: 401 SKL_SEC_003")
        void signInOfTheOwner_isRefusedAndStartsNothing() throws Exception {
            // Act: the person who owns the agent calls with a sign-in.
            ResultActions answer = mockMvc.perform(
                    in(tenant, post(ticketStartsPath(dutyRunId)), ownerJwt(tenant), ticketBody()));

            // Assert: the sign-in is refused, and the ticket is as it was.
            answer.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));
            assertNothingStarted(ticketId);
        }

        @Test
        @DisplayName("A call without a token is refused: 401 SKL_SEC_003")
        void noToken_isRefusedAndStartsNothing() throws Exception {
            // Act: a caller sends the request without any credential.
            ResultActions answer = mockMvc.perform(post(ticketStartsPath(dutyRunId))
                    .contentType(MediaType.APPLICATION_JSON).content(ticketBody()));

            // Assert: the call is refused, and the ticket is as it was.
            answer.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));
            assertNothingStarted(ticketId);
        }

        @Test
        @DisplayName("The run of another organization's agent is not found: 404 SKL_AGW_012")
        void runOfAnotherOrganizationsAgent_isNotFoundAndStartsNothing() throws Exception {
            // Arrange
            // Another organization has an agent of its own.
            Tenant otherTenant = newTenant();
            UUID otherAgentUserId = UUID.fromString(createAgent(otherTenant, uniqueAgentName(), AgentFlow.ROUTINE,
                    AgentProvider.ANTHROPIC, "KAZAN", "SKILLS"));
            // A duty run of that agent is running there.
            UUID foreignRunId = aRunningDutyRun(otherTenant.organization().getId(),
                    aDutyOfAnotherOrganization(otherTenant, otherAgentUserId), otherAgentUserId);

            // Act: the agent of this organization names that run.
            ResultActions answer = startTicket(machineToken, foreignRunId);

            // Assert: the run is not found, and the ticket is as it was.
            answer.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("SKL_AGW_012"));
            assertNothingStarted(ticketId);
        }

        @Test
        @DisplayName("A run of another organization that names the calling agent is not found: 404 SKL_AGW_012")
        void runOfAnotherOrganizationThatNamesTheAgent_isNotFoundAndStartsNothing() throws Exception {
            // Arrange: another organization has a running run of its own duty, and both name this agent.
            Tenant otherTenant = newTenant();
            UUID foreignRunId = aRunningDutyRun(otherTenant.organization().getId(),
                    aDutyOfAnotherOrganization(otherTenant, agentUserId), agentUserId);

            // Act: the agent names that run.
            ResultActions answer = startTicket(machineToken, foreignRunId);

            // Assert: the run is not found, and the ticket is as it was.
            answer.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("SKL_AGW_012"));
            assertNothingStarted(ticketId);
        }

        @Test
        @DisplayName("The machine of a person finds no run, not even when the person owns the agent: 404 SKL_AGW_012")
        void machineOfAPerson_findsNoRunAndStartsNothing() throws Exception {
            // Arrange: the person who owns the agent has a machine.
            String personToken = issueMachineToken(ownerUserId(tenant));

            // Act: that machine names the duty run of the agent.
            ResultActions answer = startTicket(personToken, dutyRunId);

            // Assert: the run is not found, and the ticket is as it was.
            answer.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("SKL_AGW_012"));
            assertNothingStarted(ticketId);
        }

        @Test
        @DisplayName("A request that names no ticket is refused: 422 GEN_VAL_001")
        void noTicketId_isRefusedAndStartsNothing() throws Exception {
            // Act: the session sends a body without a ticket.
            ResultActions answer = mockMvc.perform(asAgent(machineToken, post(ticketStartsPath(dutyRunId)), "{}"));

            // Assert: the answer names the missing field, and the agent's ticket is as it was.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.ticketId")
                            .value(AgentRunConstant.TICKET_ID_REQUIRED_MESSAGE));
            assertNothingStarted(ticketId);
        }

        @Test
        @DisplayName("A duty with a weekly maximum of 0 starts nothing: 409 SKL_DTY_009")
        void weeklyMaximumOfZero_isRefusedAndStartsNothing() throws Exception {
            // Arrange: nobody allowed the duty to start tickets.
            DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, dutyId, 0);

            // Act: the session of the duty run asks to start the ticket.
            ResultActions answer = startTicket(machineToken, dutyRunId);

            // Assert: the start is refused, and the ticket is as it was.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SKL_DTY_009"));
            assertNothingStarted(ticketId);
        }
    }

    @Nested
    @DisplayName("Submitting the plan of a ticket a duty run started")
    class SubmitPlan {

        @Test
        @DisplayName("A plan for a repository other than the duty's is refused and not stored: 422 SKL_AGW_055")
        void repositoryOtherThanTheDutys_isRefusedAndNotStored() throws Exception {
            // Arrange
            // The GitHub installation lists the repository the plan will name, which is also ACTIVE in Skills, so only
            // the rule of the duty can refuse it.
            doReturn(true).when(githubClient).isEnabledFor(organizationId);
            doReturn(List.of(new GithubRepositoryPayload(1L, APPROVAL_REPOSITORY, true)))
                    .when(githubClient).listRepositories();
            // The duty run, whose duty works in another repository, starts the ticket.
            startTicket(machineToken, dutyRunId).andExpect(status().isCreated());
            String planRunId = runIdOf(ticketId.toString(), agentUserId.toString());
            awaitFired(planRunId);
            // The session of the plan run starts it.
            mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + planRunId + "/start"),
                    "{\"sessionId\":\"session-plan\"}")).andExpect(status().isOk());

            // Act: that session submits a plan for the repository the duty does not work in.
            ResultActions answer = mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + planRunId + "/plan"),
                    "{\"repository\":\"" + APPROVAL_REPOSITORY
                            + "\",\"content\":\"# Plan\",\"fileScope\":[\"src/\"]}"));

            // Assert: the plan is refused, and the ticket has no plan version.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("SKL_AGW_055"));
            assertThat(count("SELECT count(*) FROM skills.agent_plan_versions WHERE ticket_id = ?", ticketId)).isZero();
        }
    }
}
