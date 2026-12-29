package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.duty.support.DutyFixture;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Purpose:
 * Proves on the real database that a running duty run starts work on a new ticket its agent made, and on no other: the
 * agent on the ticket, the plan run that names the duty and the comment are stored together or not at all.
 *
 * Bigger picture:
 * Every test begins with a duty that may start one ticket a week, a run of it that has been running for an hour, and
 * the agent as a member of the board. A ticket is stored with plain SQL, because the creator and the time it was made
 * decide whether it may be started. A race test holds a row in a transaction of its own and waits until the start is
 * blocked by it, so the order it is about really happens.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("Starting work on a ticket from a duty run")
class AgentRunDutyTicketStartIT extends AbstractAgentRunIT {

    private static final String COMMENT_OF_SAMPLE_DUTY = "Duty `Sample duty` started work on this ticket.";

    private String agentId;
    private UUID agentUserId;
    private User agent;
    private UUID organizationId;
    private UUID agentBoardId;
    private UUID dutyId;
    private UUID dutyRunId;

    @BeforeEach
    void setUpRunningDutyRun() throws Exception {
        agentId = fireableAgent();
        agentUserId = UUID.fromString(agentId);
        agent = userRepository.findById(agentUserId).orElseThrow();
        organizationId = tenant.organization().getId();
        agentBoardId = UUID.fromString(boardId);
        addAgentToBoard(agentBoardId);
        dutyId = insertActiveDuty(agentId);
        DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, dutyId, 1);
        dutyRunId = aRunningDutyRun(organizationId, dutyId);
    }

    @Test
    @DisplayName("The agent's own new ticket gets the agent, one plan run that names the duty, and one comment")
    void ownNewTicket_getsTheAgentAPlanRunAndAComment() {
        // Arrange: the agent made a ticket during its duty run.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);

        // Act: the duty run starts the ticket.
        AgentRun startedRun = agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId);

        // Assert
        // The agent is the only assignee, and the comment in its name says which duty started the work.
        assertEquals(List.of(agentUserId), assignees(ticketId));
        assertEquals(List.of(COMMENT_OF_SAMPLE_DUTY), comments(ticketId));
        assertEquals(1, agentCommentsContaining(ticketId.toString(), agentId, COMMENT_OF_SAMPLE_DUTY));
        // The ticket has one run: a queued plan run of the agent that names the duty.
        assertEquals(List.of(startedRun.getId()), runs(ticketId));
        Map<String, Object> storedRun = jdbcTemplate.queryForMap("SELECT kind::text AS kind, state::text AS state, "
                + "organization_id, agent_user_id, agent_owner_user_id, duty_id, started_by_duty_id "
                + "FROM kaya.agent_runs WHERE id = ?", startedRun.getId());
        assertEquals("PLAN", storedRun.get("kind"));
        assertEquals("QUEUED", storedRun.get("state"));
        assertEquals(organizationId, storedRun.get("organization_id"));
        assertEquals(agentUserId, storedRun.get("agent_user_id"));
        assertEquals(UUID.fromString(ownerUserId(tenant)), storedRun.get("agent_owner_user_id"));
        assertNull(storedRun.get("duty_id"));
        assertEquals(dutyId, storedRun.get("started_by_duty_id"));
        // The agent is fired for it once the start is stored.
        awaitFired(startedRun.getId().toString());
    }

    @Test
    @DisplayName("A ticket a person made is refused with KAY_DTY_010")
    void ticketOfAPerson_isRefused() {
        // Arrange: a person made the ticket.
        UUID ticketId = aTicketOf(tenant.member().getUser().getId(), agentBoardId);

        // Act: the duty run asks to start it.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the ticket is as it was.
        assertEquals("KAY_DTY_010", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("A ticket another agent made is refused with KAY_DTY_010")
    void ticketOfAnotherAgent_isRefused() {
        // Arrange: another agent of the organization made the ticket.
        String otherAgentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC,
                "KAZAN");
        UUID ticketId = aTicketOf(UUID.fromString(otherAgentId), agentBoardId);

        // Act: the duty run asks to start it.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the ticket is as it was.
        assertEquals("KAY_DTY_010", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("A ticket the agent made in an earlier run is refused with KAY_DTY_010")
    void ticketMadeBeforeTheRunStarted_isRefused() {
        // Arrange
        // An earlier run of the duty ended before this one started.
        String earlierRunId = insertDutyRun(dutyId, agentId, AgentRunState.SUCCEEDED);
        jdbcTemplate.update("UPDATE kaya.agent_runs SET started_at = now() - interval '4 hours', "
                + "finished_at = now() - interval '2 hours' WHERE id = ?::uuid", earlierRunId);
        // The agent made the ticket during that earlier run.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        jdbcTemplate.update("UPDATE kazan.tickets SET created_at = now() - interval '3 hours' WHERE id = ?", ticketId);

        // Act: the running duty run asks to start it.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the ticket is as it was.
        assertEquals("KAY_DTY_010", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("A ticket whose assignee a person removed is refused with KAY_DTY_010")
    void ticketWhoseAssigneeWasRemoved_isRefused() {
        // Arrange: the agent was put on its own ticket and taken off again.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        assignAgentWithoutEvent(ticketId.toString(), agentId);
        jdbcTemplate.update("UPDATE kazan.ticket_assignees SET deleted = TRUE WHERE ticket_id = ?", ticketId);

        // Act: the duty run asks to start it.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the agent stays off the ticket.
        assertEquals("KAY_DTY_010", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("A second request for the same ticket is refused with KAY_DTY_012 and adds nothing")
    void secondRequestForTheTicket_isRefused() {
        // Arrange: the duty may start two tickets a week, and its run has started this one.
        DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, dutyId, 2);
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        AgentRun startedRun = agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId);

        // Act: the duty run asks to start the same ticket again.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the ticket has only what the first start stored.
        assertEquals("KAY_DTY_012", refusal.getErrorCode());
        assertEquals(List.of(agentUserId), assignees(ticketId));
        assertEquals(List.of(startedRun.getId()), runs(ticketId));
        assertEquals(List.of(COMMENT_OF_SAMPLE_DUTY), comments(ticketId));
    }

    @Test
    @DisplayName("Of two tickets started at the same moment with one start left this week, one is started")
    void twoStartsAtOnceWithOneLeft_startOneTicket() throws Exception {
        // Arrange: the agent made two tickets, and the duty may start one.
        List<UUID> ticketIds = List.of(aTicketOf(agentUserId, agentBoardId), aTicketOf(agentUserId, agentBoardId));
        List<UUID> startedTicketIds = new ArrayList<>();
        List<UUID> refusedTicketIds = new ArrayList<>();
        ExecutorService executor = pool(2);

        // Act: both starts wait for the duty, whose row a transaction of the test holds, then run.
        try {
            Holder dutyLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM kaya.duties WHERE id = ? FOR UPDATE", dutyId), true);
            List<Future<AgentRun>> starts = startAll(executor, List.<Callable<AgentRun>>of(
                    () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketIds.getFirst()),
                    () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketIds.getLast())));
            awaitBlockedSessions(2);
            dutyLock.end();
            for (int position = 0; position < starts.size(); position++) {
                try {
                    starts.get(position).get(60, TimeUnit.SECONDS);
                    startedTicketIds.add(ticketIds.get(position));
                } catch (ExecutionException failure) {
                    // The start that came second is told that the duty used its weekly maximum.
                    assertEquals("KAY_DTY_009",
                            assertInstanceOf(ConflictException.class, failure.getCause()).getErrorCode());
                    refusedTicketIds.add(ticketIds.get(position));
                }
            }
        } finally {
            executor.shutdownNow();
        }

        // Assert
        // One start won and the other was refused.
        assertEquals(1, startedTicketIds.size(), "one start wins");
        assertEquals(1, refusedTicketIds.size(), "the other start is refused");
        // Only the ticket of the winner has the agent, a run and a comment.
        assertEquals(List.of(agentUserId), assignees(startedTicketIds.getFirst()));
        assertEquals(1, runs(startedTicketIds.getFirst()).size());
        assertEquals(List.of(COMMENT_OF_SAMPLE_DUTY), comments(startedTicketIds.getFirst()));
        assertNothingStarted(refusedTicketIds.getFirst());
    }

    @Test
    @DisplayName("A start of more than seven days ago does not count towards the weekly maximum")
    void startOlderThanSevenDays_doesNotCount() {
        // Arrange
        // The duty, which may start one ticket a week, started another ticket a little more than seven days ago.
        UUID earlierTicketId = aTicketOf(agentUserId, agentBoardId);
        jdbcTemplate.update("""
                INSERT INTO kaya.agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id, kind,
                                             state, started_by_duty_id, created_at)
                VALUES (?, ?, ?, ?::uuid, 'PLAN'::kaya_agent_run_kind_enum, 'SUCCEEDED'::kaya_agent_run_state_enum, ?,
                        now() - interval '7 days 1 minute')
                """, organizationId, earlierTicketId, agentUserId, ownerUserId(tenant), dutyId);
        // The agent made a new ticket.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);

        // Act: the duty run starts the new ticket.
        AgentRun startedRun = agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId);

        // Assert: the ticket is started.
        assertEquals(List.of(startedRun.getId()), runs(ticketId));
        assertEquals(List.of(agentUserId), assignees(ticketId));
    }

    @Test
    @DisplayName("A duty with a weekly maximum of 0 starts nothing: KAY_DTY_009")
    void maximumOfZero_startsNothing() {
        // Arrange: nobody allowed the duty to start tickets.
        DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, dutyId, 0);
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);

        // Act: the duty run asks to start a ticket.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the ticket is as it was.
        assertEquals("KAY_DTY_009", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("The run of a stopped duty starts nothing: KAY_AGW_054")
    void stoppedDuty_startsNothing() {
        // Arrange: the duty was stopped, and its run is still running.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        jdbcTemplate.update("UPDATE kaya.duties SET status = 'STOPPED'::kaya_duty_status_enum WHERE id = ?", dutyId);

        // Act: the duty run asks to start a ticket.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the ticket is as it was.
        assertEquals("KAY_AGW_054", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("The run of a paused duty starts nothing: KAY_AGW_054")
    void pausedDuty_startsNothing() {
        // Arrange: the duty was paused, and its run is still running.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        jdbcTemplate.update("UPDATE kaya.duties SET status = 'PAUSED'::kaya_duty_status_enum WHERE id = ?", dutyId);

        // Act: the duty run asks to start a ticket.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the ticket is as it was.
        assertEquals("KAY_AGW_054", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = AgentRunState.class, names = {"QUEUED", "RUNNING"}, mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("A duty run that has ended starts nothing: KAY_AGW_019")
    void endedRun_startsNothing(AgentRunState endState) {
        // Arrange: the agent made a ticket, and then its duty run ended.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        jdbcTemplate.update("UPDATE kaya.agent_runs SET state = ?::kaya_agent_run_state_enum, finished_at = now() "
                + "WHERE id = ?", endState.name(), dutyRunId);

        // Act: a session that lives on asks to start the ticket.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the ticket is as it was.
        assertEquals("KAY_AGW_019", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("An agent that may only view the ticket's board starts nothing: KAZ_SEC_002")
    void agentAsViewer_startsNothing() {
        // Arrange: the agent made a ticket and may now only view its board.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        jdbcTemplate.update("UPDATE kazan.board_members SET role = 'VIEWER'::kazan_board_member_role_enum "
                + "WHERE board_id = ? AND user_id = ?", agentBoardId, agentUserId);

        // Act: the duty run asks to start the ticket.
        ForbiddenException refusal = assertThrows(ForbiddenException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the ticket is as it was.
        assertEquals("KAZ_SEC_002", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("An agent that was taken off the ticket's board starts nothing: KAZ_NOT_002")
    void agentOffTheBoard_startsNothing() {
        // Arrange: the agent made a ticket and was then removed from its board.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        jdbcTemplate.update("UPDATE kazan.board_members SET deleted = TRUE WHERE board_id = ? AND user_id = ?",
                agentBoardId, agentUserId);

        // Act: the duty run asks to start the ticket.
        NotFoundException refusal = assertThrows(NotFoundException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the start is refused, and the ticket is as it was.
        assertEquals("KAZ_NOT_002", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("A ticket that moves to another board while the start waits is checked on its new board: KAZ_NOT_002")
    void ticketMovedWhileTheStartWaits_isCheckedOnItsNewBoard() throws Exception {
        // Arrange: the agent made a ticket on its board, and is no member of a second board.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        UUID newBoardId = aBoardIn(organizationId);
        AtomicInteger holderPid = new AtomicInteger();
        ExecutorService executor = pool(1);

        // Act and Assert: the start waits for the duty while the ticket moves, then is refused.
        try {
            // A transaction of the test holds the duty, moves the ticket and does not commit yet.
            Holder move = hold(executor, () -> {
                holderPid.set(backendPid());
                jdbcTemplate.queryForList("SELECT id FROM kaya.duties WHERE id = ? FOR UPDATE", dutyId);
                jdbcTemplate.update("UPDATE kazan.tickets SET board_id = ? WHERE id = ?", newBoardId, ticketId);
            }, true);
            Future<AgentRun> start = executor.submit(
                    () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));
            awaitSessionBlockedBy(holderPid.get());
            move.end();
            ExecutionException failure = assertThrows(ExecutionException.class, () -> start.get(60, TimeUnit.SECONDS));
            assertEquals("KAZ_NOT_002",
                    assertInstanceOf(NotFoundException.class, failure.getCause()).getErrorCode());
        } finally {
            executor.shutdownNow();
        }
        // The ticket got nothing.
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("A run queued in parallel for the ticket refuses the start with KAY_AGW_016 and undoes the assignee")
    void runQueuedInParallel_takesTheAssigneeBack() throws Exception {
        // Arrange: the agent made a ticket that has no run yet.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);
        UUID otherRunId = UUID.randomUUID();
        AtomicInteger holderPid = new AtomicInteger();
        ExecutorService executor = pool(1);

        // Act and Assert: the start waits for the other run when it stores its own, then is refused.
        try {
            // A transaction of the test queues another run of the ticket and does not commit yet, so the start cannot
            // see that run.
            Holder otherRun = hold(executor, () -> {
                holderPid.set(backendPid());
                jdbcTemplate.update("""
                        INSERT INTO kaya.agent_runs (id, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     kind)
                        VALUES (?, ?, ?, ?, ?::uuid, 'PLAN'::kaya_agent_run_kind_enum)
                        """, otherRunId, organizationId, ticketId, agentUserId, ownerUserId(tenant));
            }, true);
            Future<AgentRun> start = executor.submit(
                    () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));
            awaitSessionBlockedBy(holderPid.get());
            otherRun.end();
            ExecutionException failure = assertThrows(ExecutionException.class, () -> start.get(60, TimeUnit.SECONDS));
            assertEquals("KAY_AGW_016",
                    assertInstanceOf(ConflictException.class, failure.getCause()).getErrorCode());
        } finally {
            executor.shutdownNow();
        }
        // The ticket has only the other run, and the start left no assignee and no comment.
        assertEquals(List.of(otherRunId), runs(ticketId));
        assertEquals(List.of(), assignees(ticketId));
        assertEquals(List.of(), comments(ticketId));
    }

    @Test
    @DisplayName("A start that is rolled back leaves no assignee, no run and no comment")
    void rolledBackStart_leavesNothing() {
        // Arrange: the agent made a ticket.
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);

        // Act: the transaction around the start is rolled back after the start has done its work.
        new TransactionTemplate(transactionManager).executeWithoutResult((TransactionStatus transaction) -> {
            AgentRun startedRun = agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId);
            // Send what the start wrote to the database, so the three rows can be read before the rollback.
            transaction.flush();
            assertEquals(List.of(agentUserId), assignees(ticketId));
            assertEquals(List.of(startedRun.getId()), runs(ticketId));
            assertEquals(List.of(COMMENT_OF_SAMPLE_DUTY), comments(ticketId));
            transaction.setRollbackOnly();
        });

        // Assert: none of the three is left.
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("A run that names a duty of another organization starts nothing: KAY_AGW_054")
    void dutyOfAnotherOrganization_isNotFound() {
        // Arrange
        // Another organization has an active duty that names this agent and may start a ticket.
        UUID foreignDutyId = aDutyOfAnotherOrganization(newTenant());
        // A running run of the agent's own organization names that duty.
        UUID runOfForeignDutyId = aRunningDutyRun(organizationId, foreignDutyId);
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);

        // Act: that run asks to start the agent's ticket.
        ConflictException refusal = assertThrows(ConflictException.class,
                () -> agentRunService.startTicketByDutyRun(agent, runOfForeignDutyId, ticketId));

        // Assert: the duty counts as gone, and the ticket is as it was.
        assertEquals("KAY_AGW_054", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("A run of another organization is not found, even when it names the agent: KAY_AGW_012")
    void runOfAnotherOrganization_isNotFound() {
        // Arrange: another organization has a running run of its own duty, and both name this agent.
        Tenant otherTenant = newTenant();
        UUID foreignRunId = aRunningDutyRun(otherTenant.organization().getId(),
                aDutyOfAnotherOrganization(otherTenant));
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);

        // Act: the agent asks to start its ticket for that run.
        NotFoundException refusal = assertThrows(NotFoundException.class,
                () -> agentRunService.startTicketByDutyRun(agent, foreignRunId, ticketId));

        // Assert: the run is not found, and the ticket is as it was.
        assertEquals("KAY_AGW_012", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("A ticket of another organization is not found, even when the agent made it: KAY_AGW_039")
    void ticketOfAnotherOrganization_isNotFound() {
        // Arrange: a board of another organization has the agent as a member and a ticket that names it as creator.
        UUID foreignBoardId = aBoardIn(newTenant().organization().getId());
        addAgentToBoard(foreignBoardId);
        UUID ticketId = aTicketOf(agentUserId, foreignBoardId);

        // Act: the duty run asks to start that ticket.
        NotFoundException refusal = assertThrows(NotFoundException.class,
                () -> agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId));

        // Assert: the ticket is not found, and it is as it was.
        assertEquals("KAY_AGW_039", refusal.getErrorCode());
        assertNothingStarted(ticketId);
    }

    @Test
    @DisplayName("Markup in the name of the duty is stored inside one code span on one line")
    void dutyNameWithMarkup_isStoredAsCode() {
        // Arrange: the duty's name holds backticks, a line break, a link and a mention.
        jdbcTemplate.update("UPDATE kaya.duties SET name = ? WHERE id = ?",
                "Check `links`\n[docs](https://docs.example) @sample.person", dutyId);
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);

        // Act: the duty run starts the ticket.
        agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId);

        // Assert: the only backticks are the two around the name, and the name has no line break.
        assertEquals(List.of("Duty `Check 'links' [docs](https://docs.example) @sample.person` "
                + "started work on this ticket."), comments(ticketId));
    }

    @Test
    @DisplayName("An agent with two busy runs is not refused: its new run is queued and waits unfired")
    void agentWithTwoBusyRuns_queuesARunThatWaits() {
        // Arrange: besides its duty run, the agent has a running run of a second duty, so it has no free place.
        insertDutyRun(insertActiveDuty(agentId), agentId, AgentRunState.RUNNING);
        UUID ticketId = aTicketOf(agentUserId, agentBoardId);

        // Act: the duty run starts the ticket.
        AgentRun startedRun = agentRunService.startTicketByDutyRun(agent, dutyRunId, ticketId);
        // The commit asked for a fire; wait until that request has been handled.
        awaitFireRoundsDone();

        // Assert: the run is stored for the ticket and was not fired.
        assertEquals(List.of(startedRun.getId()), runs(ticketId));
        Map<String, Object> storedRun = run(startedRun.getId().toString());
        assertEquals("QUEUED", storedRun.get("state"));
        assertNull(storedRun.get("fired_at"));
    }

    // A run of the given duty for the agent that has been running for an hour.
    private UUID aRunningDutyRun(UUID runOrganizationId, UUID runDutyId) {
        UUID runId = DutyFixture.insertRun(jdbcTemplate, runOrganizationId, runDutyId, agentUserId,
                UUID.fromString(ownerUserId(tenant)), AgentRunState.RUNNING);
        jdbcTemplate.update("UPDATE kaya.agent_runs SET started_at = now() - interval '1 hour' WHERE id = ?", runId);
        return runId;
    }

    // An active duty of the other organization that names the agent of this one and may start one ticket a week, so
    // only its organization can refuse it.
    private UUID aDutyOfAnotherOrganization(Tenant otherTenant) {
        UUID otherOrganizationId = otherTenant.organization().getId();
        UUID foreignDutyId = DutyFixture.insertDuty(jdbcTemplate, otherOrganizationId, agentUserId,
                otherTenant.owner().getUser().getId(), DutyStatus.ACTIVE,
                DutyFixture.insertRepository(jdbcTemplate, otherOrganizationId));
        DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, foreignDutyId, 1);
        return foreignDutyId;
    }

    // A board of the organization without members.
    private UUID aBoardIn(UUID boardOrganizationId) {
        UUID newBoardId = UUID.randomUUID();
        String prefix = "D" + uniqueSuffix().substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                newBoardId, "Board " + prefix, prefix, "board-" + newBoardId, boardOrganizationId);
        // Every board has exactly one backlog, and reading a ticket reads its board with that backlog.
        jdbcTemplate.update("INSERT INTO kazan.backlogs (id, board_id) VALUES (?, ?)", UUID.randomUUID(), newBoardId);
        return newBoardId;
    }

    // Makes the agent a MEMBER of the board, the lowest role that gets work there.
    private void addAgentToBoard(UUID joinedBoardId) {
        jdbcTemplate.update("INSERT INTO kazan.board_members (id, role, board_id, user_id) "
                + "VALUES (?, 'MEMBER'::kazan_board_member_role_enum, ?, ?)", UUID.randomUUID(), joinedBoardId,
                agentUserId);
    }

    // A ticket in TODO that the user made just now, with nobody on it.
    private UUID aTicketOf(UUID creatorUserId, UUID ticketBoardId) {
        UUID ticketId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id)
                VALUES (?, 'Sample ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?)
                """, ticketId, "KEY-" + ticketId, ticketBoardId, creatorUserId);
        return ticketId;
    }

    // The users on the ticket now; a removed assignee is left out.
    private List<UUID> assignees(UUID ticketId) {
        return jdbcTemplate.queryForList(
                "SELECT user_id FROM kazan.ticket_assignees WHERE ticket_id = ? AND deleted = FALSE", UUID.class,
                ticketId);
    }

    // Every run of the ticket, in any state.
    private List<UUID> runs(UUID ticketId) {
        return jdbcTemplate.queryForList("SELECT id FROM kaya.agent_runs WHERE ticket_id = ?", UUID.class, ticketId);
    }

    // The text of every comment on the ticket.
    private List<String> comments(UUID ticketId) {
        return jdbcTemplate.queryForList("SELECT content FROM kazan.comments WHERE ticket_id = ?", String.class,
                ticketId);
    }

    // A refused or undone start leaves the ticket without an assignee, a run and a comment.
    private void assertNothingStarted(UUID ticketId) {
        assertEquals(List.of(), assignees(ticketId), "nobody is on the ticket");
        assertEquals(List.of(), runs(ticketId), "the ticket has no run");
        assertEquals(List.of(), comments(ticketId), "the ticket has no comment");
    }
}
