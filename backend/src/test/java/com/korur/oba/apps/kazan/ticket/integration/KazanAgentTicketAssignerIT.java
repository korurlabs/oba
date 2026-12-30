package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.agent.service.AgentTicketAssigner;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

/**
 * Purpose:
 * Puts an agent on its own free ticket against Kazan's tables on the Flyway-migrated database, through the bean
 * agent work gets, {@link com.korur.oba.apps.kazan.ticket.helper.KazanAgentTicketAssigner}, inside a transaction
 * of the caller as agent work calls it.
 *
 * Bigger picture:
 * The assignment must not be announced to agent work. The agent has an owner and a routine and the organization
 * has its workflows, so an announcement in a person's name would queue a run. An announcement in an agent's name
 * queues none, so the test also looks for the event itself. The routine's secret cannot be decrypted, so a queued
 * run never reaches the vendor. Each refusal must leave the assignee rows as they were.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@RecordApplicationEvents
class KazanAgentTicketAssignerIT extends AbstractAgentIT {

    @Autowired
    private AgentTicketAssigner agentTicketAssigner;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private ApplicationEvents applicationEvents;

    private Tenant tenant;
    private UUID organizationId;
    private UUID boardId;
    private UUID agentUserId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        boardId = board(organizationId);
        agentUserId = agentWithKazan(tenant);
        // The agent works on the board as a member, the lowest role that gets work there.
        jdbcTemplate.update("INSERT INTO kazan.board_members (id, role, board_id, user_id) "
                + "VALUES (gen_random_uuid(), 'MEMBER'::kazan_board_member_role_enum, ?, ?)", boardId, agentUserId);
        giveAgentToTenantOwner(tenant, agentUserId.toString());
        giveAgentARoutine(agentUserId);
        publishAgentWorkflows(tenant);
    }

    private UUID agentWithKazan(Tenant agentTenant) {
        return UUID.fromString(createAgent(agentTenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC,
                "KAZAN"));
    }

    // A routine makes the agent one that can be started; its secret is no ciphertext, so no fire leaves the test.
    private void giveAgentARoutine(UUID routineAgentUserId) {
        jdbcTemplate.update("INSERT INTO shrine.agent_routines (organization_id, user_id, routine_id, "
                        + "routine_secret_encrypted, routine_secret_prefix) VALUES (?, ?, ?, ?, ?)",
                organizationId, routineAgentUserId, ROUTINE_ID, "not-a-ciphertext", "placeholder");
    }

    private UUID board(UUID boardOrganizationId) {
        UUID id = UUID.randomUUID();
        String prefix = "A" + uniqueSuffix().substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                id, "board " + prefix, prefix, "board-" + id, boardOrganizationId);
        // Every board has exactly one backlog, and reading a ticket reads its board with that backlog.
        jdbcTemplate.update("INSERT INTO kazan.backlogs (id, board_id) VALUES (?, ?)", UUID.randomUUID(), id);
        return id;
    }

    private UUID ticket(UUID ticketBoardId, UUID creatorUserId, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, description, key, type, status, mission_rank, board_id,
                                           created_by_id, deleted)
                VALUES (?, 'Export the invoices', 'As CSV', ?, 'FEATURE'::kazan_ticket_type_enum,
                        'TODO'::kazan_ticket_status_enum, 'M'::kazan_mission_rank_enum, ?, ?, ?)
                """, id, "KEY-" + id, ticketBoardId, creatorUserId, deleted);
        return id;
    }

    // Every assignee row of the ticket, removed ones included, as the user and whether it was removed.
    private List<String> assigneeRows(UUID ticketId) {
        return jdbcTemplate.queryForList("SELECT user_id::text || ':' || deleted::text FROM kazan.ticket_assignees "
                + "WHERE ticket_id = ? ORDER BY 1", String.class, ticketId);
    }

    private void assignInTransaction(UUID ticketId, UUID userId) {
        transactionTemplate.executeWithoutResult((TransactionStatus status) ->
                agentTicketAssigner.assignForDutyStart(organizationId, ticketId, userId));
    }

    @Nested
    @DisplayName("Putting an agent on its own free ticket for its duty")
    class AssignForDutyStart {

        @Test
        @DisplayName("The agent's own ticket gets exactly one assignee, the agent, unannounced and with no run queued")
        void ownFreeTicket_getsTheAgentAndQueuesNoRun() {
            // Arrange: the agent made a ticket.
            UUID ticketId = ticket(boardId, agentUserId, false);

            // Act: put the agent on it.
            assignInTransaction(ticketId, agentUserId);

            // Assert: one live row names the agent, nothing announced it, and agent work queued nothing.
            assertThat(assigneeRows(ticketId)).containsExactly(agentUserId + ":false");
            assertThat(applicationEvents.stream(TicketAssigneesAddedEvent.class)).isEmpty();
            assertThat(count("SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?", ticketId)).isZero();
        }

        @Test
        @DisplayName("A deleted ticket is not found")
        void deletedTicket_isNotFound() {
            // Arrange: the agent's ticket was deleted.
            UUID ticketId = ticket(boardId, agentUserId, true);

            // Act and Assert: it is not found, and nobody is assigned.
            assertThatThrownBy(() -> assignInTransaction(ticketId, agentUserId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException ex) ->
                            assertThat(ex.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode()));
            assertThat(assigneeRows(ticketId)).isEmpty();
        }

        @Test
        @DisplayName("A ticket of another organization is not found")
        void ticketOfAnotherOrganization_isNotFound() {
            // Arrange: a ticket on a board of another organization that names the agent as creator.
            UUID ticketId = ticket(board(newTenant().organization().getId()), agentUserId, false);

            // Act and Assert: it is not found, and nobody is assigned.
            assertThatThrownBy(() -> assignInTransaction(ticketId, agentUserId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException ex) ->
                            assertThat(ex.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode()));
            assertThat(assigneeRows(ticketId)).isEmpty();
        }

        @Test
        @DisplayName("A ticket another user made is refused")
        void ticketOfAnotherCreator_isRefused() {
            // Arrange: a person made the ticket.
            UUID ticketId = ticket(boardId, tenant.member().getUser().getId(), false);
            // Who is on the ticket before the call.
            List<String> before = assigneeRows(ticketId);

            // Act and Assert: it is refused as a server failure, and the assignees stay as they were.
            assertThatThrownBy(() -> assignInTransaction(ticketId, agentUserId))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
            assertThat(assigneeRows(ticketId)).isEqualTo(before);
        }

        @Test
        @DisplayName("A ticket somebody is on already is refused")
        void assignedTicket_isRefused() {
            // Arrange: a person is on the agent's ticket.
            UUID ticketId = ticket(boardId, agentUserId, false);
            jdbcTemplate.update("INSERT INTO kazan.ticket_assignees (id, ticket_id, user_id) VALUES (?, ?, ?)",
                    UUID.randomUUID(), ticketId, tenant.member().getUser().getId());
            // Who is on the ticket before the call.
            List<String> before = assigneeRows(ticketId);

            // Act and Assert: it is refused as a server failure, and the assignees stay as they were.
            assertThatThrownBy(() -> assignInTransaction(ticketId, agentUserId))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
            assertThat(assigneeRows(ticketId)).isEqualTo(before);
        }

        @Test
        @DisplayName("A ticket whose assignee was removed is refused")
        void removedAssignee_isRefused() {
            // Arrange: a person was put on the agent's ticket and removed again.
            UUID ticketId = ticket(boardId, agentUserId, false);
            jdbcTemplate.update("INSERT INTO kazan.ticket_assignees (id, ticket_id, user_id) VALUES (?, ?, ?)",
                    UUID.randomUUID(), ticketId, tenant.member().getUser().getId());
            jdbcTemplate.update("UPDATE kazan.ticket_assignees SET deleted = TRUE WHERE ticket_id = ?", ticketId);
            // The assignee rows before the call, the removed one included.
            List<String> before = assigneeRows(ticketId);

            // Act and Assert: it is refused as a server failure, and the assignee rows stay as they were.
            assertThatThrownBy(() -> assignInTransaction(ticketId, agentUserId))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
            assertThat(assigneeRows(ticketId)).isEqualTo(before);
        }

        @Test
        @DisplayName("An agent that was taken off the ticket's board is refused as no board member")
        void agentOffTheBoard_isNotFound() {
            // Arrange: the agent made a ticket and was then removed from its board.
            UUID ticketId = ticket(boardId, agentUserId, false);
            jdbcTemplate.update("UPDATE kazan.board_members SET deleted = TRUE WHERE board_id = ? AND user_id = ?",
                    boardId, agentUserId);

            // Act and Assert: the membership is not found, and nobody is assigned.
            assertThatThrownBy(() -> assignInTransaction(ticketId, agentUserId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException ex) ->
                            assertThat(ex.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.NOT_BOARD_MEMBER_FOUND.getCode()));
            assertThat(assigneeRows(ticketId)).isEmpty();
        }

        @Test
        @DisplayName("An agent that may only view the ticket's board is refused")
        void agentAsViewer_isForbidden() {
            // Arrange: the agent made a ticket and may now only view its board.
            UUID ticketId = ticket(boardId, agentUserId, false);
            jdbcTemplate.update("UPDATE kazan.board_members SET role = 'VIEWER'::kazan_board_member_role_enum "
                    + "WHERE board_id = ? AND user_id = ?", boardId, agentUserId);

            // Act and Assert: the role is too low, and nobody is assigned.
            assertThatThrownBy(() -> assignInTransaction(ticketId, agentUserId))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(
                                    ExceptionDomainKazanError.SEC_INSUFFICIENT_BOARD_PERMISSIONS.getCode()));
            assertThat(assigneeRows(ticketId)).isEmpty();
        }

        @Test
        @DisplayName("An agent without access to Kazan is refused")
        void agentWithoutKazan_isRefused() {
            // Arrange: an agent with no app made a ticket.
            UUID withoutKazan = UUID.fromString(createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE,
                    AgentProvider.ANTHROPIC));
            UUID ticketId = ticket(boardId, withoutKazan, false);

            // Act and Assert: it is refused for its access, and nobody is assigned.
            assertThatThrownBy(() -> assignInTransaction(ticketId, withoutKazan))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException ex) ->
                            assertThat(ex.getErrorCode())
                                    .isEqualTo(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS.getCode()));
            assertThat(assigneeRows(ticketId)).isEmpty();
        }

        @Test
        @DisplayName("A person is never put on a ticket this way, not even on their own")
        void personOnTheirOwnTicket_isRefused() {
            // Arrange: a person with access to Kazan made the ticket.
            UUID personUserId = tenant.member().getUser().getId();
            UUID ticketId = ticket(boardId, personUserId, false);
            // Who is on the ticket before the call.
            List<String> before = assigneeRows(ticketId);

            // Act and Assert: it is refused as a server failure, and the assignees stay as they were.
            assertThatThrownBy(() -> assignInTransaction(ticketId, personUserId))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
            assertThat(assigneeRows(ticketId)).isEqualTo(before);
        }

        @Test
        @DisplayName("An agent of another organization is refused")
        void agentOfAnotherOrganization_isRefused() {
            // Arrange: an agent of another organization is named as the creator of a ticket here.
            UUID foreignAgentUserId = agentWithKazan(newTenant());
            UUID ticketId = ticket(boardId, foreignAgentUserId, false);

            // Act and Assert: it has no access in this organization, and nobody is assigned.
            assertThatThrownBy(() -> assignInTransaction(ticketId, foreignAgentUserId))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException ex) ->
                            assertThat(ex.getErrorCode())
                                    .isEqualTo(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS.getCode()));
            assertThat(assigneeRows(ticketId)).isEmpty();
        }

        @Test
        @DisplayName("Without a transaction of the caller nothing is assigned")
        void noTransaction_isRefused() {
            // Arrange: the agent made a ticket.
            UUID ticketId = ticket(boardId, agentUserId, false);

            // Act and Assert: the call without a transaction is refused.
            assertThatThrownBy(() -> agentTicketAssigner.assignForDutyStart(organizationId, ticketId, agentUserId))
                    .isInstanceOf(IllegalTransactionStateException.class);
            assertThat(assigneeRows(ticketId)).isEmpty();
        }
    }
}
