package com.korur.oba.apps.kazan.ticket.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.systemactor.entity.SystemActor;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketBulkMoveRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketMoveRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketOrderUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketStatusUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketBulkMoveResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDetailResponse;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write operations for tickets.
 */
public interface TicketService {

    /**
     * Creates a new ticket in a board.
     */
    TicketDetailResponse createTicket(User user, UUID organizationId, UUID boardId, TicketCreateRequest request);

    /**
     * Replaces a ticket with the full ticket the request sends: a null optional field clears it and an empty list
     * removes every entry. The request names the version it read, and a ticket changed since is refused. Links and
     * people are checked only when they change, since every save sends the unchanged ones back. An agent may not
     * set DONE or change the title or description; the same title and description sent back unchanged pass.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAZ_STA_043 when the ticket changed
     *         since the client read it
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when an agent
     *         sets DONE, changes the title or description, or assigns another agent
     */
    TicketDetailResponse updateTicket(User user, UUID organizationId, UUID boardId, UUID ticketId, TicketUpdateRequest request);

    /**
     * Changes only a ticket's status, for a drag on the board or a sub-ticket checkbox. It carries no version, like
     * a move, so it never fails on an unrelated edit saved meanwhile. The status rules of a full update apply: an
     * agent may not set DONE, a top-level backlog ticket stays TODO and an incident closes only with its review.
     *
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when an agent sets DONE
     */
    TicketDetailResponse updateTicketStatus(User user, UUID organizationId, UUID boardId, UUID ticketId,
            TicketStatusUpdateRequest request);

    /**
     * Deletes a ticket.
     */
    void deleteTicket(User user, UUID organizationId, UUID boardId, UUID ticketId);

    /**
     * Moves a ticket to a different sprint or status.
     */
    TicketDetailResponse moveTicket(User user, UUID organizationId, UUID boardId, UUID ticketId, TicketMoveRequest request);

    /**
     * Updates the order of a ticket.
     */
    TicketDetailResponse updateOrder(User user, UUID organizationId, UUID boardId, UUID ticketId, TicketOrderUpdateRequest request);

    /**
     * Creates a ticket directly with minimal fields.
     * Used by AI domain for batch ticket creation from suggestions.
     *
     * @param board       the board to create the ticket in
     * @param backlog     the backlog to assign (nullable)
     * @param title       ticket title
     * @param description ticket description
     * @param key         ticket key (e.g. "BOARD-1")
     * @param type        ticket type
     * @param priority    ticket priority
     * @return the created ticket detail response
     */
    TicketDetailResponse createTicketDirect(
            User user,
            Board board,
            Backlog backlog,
            String title,
            String description,
            String key,
            TicketType type,
            TicketPriority priority);

    /**
     * Opens a P1 INCIDENT ticket in a board's backlog for an incident reported by a
     * system actor, unless the incident already has an open ticket on that board.
     *
     * A system actor is no board member, so this method runs no board access check:
     * the caller must take the actor from the authenticated principal, whose authority
     * the security chain has already checked. The board row is locked for the rest of
     * the transaction, so two reports of one incident cannot both create a ticket.
     * A board of another organization than the reporter's is refused as not found.
     *
     * @param actor                 the system actor reporting the incident
     * @param organizationId        the organization bound to the reporter's credential
     * @param boardId               the board the incident ticket belongs to
     * @param playbookId            the playbook a new ticket is worked by, the one of the alert
     *                              route that chose the board, or null for none; an open ticket
     *                              of the incident keeps its own
     * @param report                the incident key, ticket title and description
     * @param ticketCreationAllowed false when the caller has reached its own limit of
     *                              new tickets; the incident is then ignored
     * @return CREATED when a ticket was created, IGNORED when nothing was written
     */
    IncidentOutcome reportIncident(
            SystemActor actor,
            UUID organizationId,
            UUID boardId,
            UUID playbookId,
            IncidentReport report,
            boolean ticketCreationAllowed);

    /**
     * Bulk-moves tickets to a different sprint or backlog within the same
     * or across boards. DELETE action is not allowed.
     *
     * @param user           the user performing the bulk move
     * @param organizationId the organization of the request, already checked by the interceptor;
     *                       every source and target board must belong to it
     * @param boardId        the source board identifier
     * @param request        the bulk move request
     */
    TicketBulkMoveResponse bulkMoveTickets(User user, UUID organizationId, UUID boardId, TicketBulkMoveRequest request);

    /**
     * Restores a soft-deleted ticket and all its cascade-deleted children.
     * Validates that the parent board is active (not deleted) and the ticket
     * is actually deleted before restoring.
     *
     * Restores: the ticket itself, comments, assignees, reviewers, ticket-labels,
     * and sub-tickets recursively.
     *
     * @param user           the user performing the restore
     * @param organizationId the organization of the request, already checked by the interceptor
     * @param boardId        the board identifier
     * @param ticketId       the ticket identifier to restore
     */
    void restoreTicket(User user, UUID organizationId, UUID boardId, UUID ticketId);

    /**
     * Sets a ticket's progress percentage and nothing else, for callers that report
     * progress outside the ticket form, such as a daily update.
     *
     * The user needs board role MEMBER or higher on the ticket's board, the same rule
     * as a ticket update, so the caller's own eligibility check never replaces it.
     *
     * @param user           the user reporting the progress
     * @param organizationId the organization the progress is reported in; a ticket on a
     *                       board of another organization is reported as not found
     * @param ticketId       the ticket identifier
     * @param percentage     the new progress, already validated by the caller to 0-100
     */
    void syncTicketPercentage(User user, UUID organizationId, UUID ticketId, int percentage);

    /**
     * Moves a ticket for an agent's run, in the agent's name: a run that starts moves its ticket from
     * TODO to IN_PROGRESS, a run that fails moves it back to TODO, a build of a DRILL ticket that finishes
     * without a pull request moves it to IN_REVIEW, and a merged pull request moves it to DONE. The move
     * happens only from one of the given statuses, so a person's later move is never undone. A top-level
     * backlog ticket stays TODO, except on a move to DONE: it is first moved, without its sub-tickets, into
     * the ACTIVE sprint of its board, as a person's move into a sprint does, because a backlog ticket may
     * only be TODO. A board without an ACTIVE sprint keeps it in the backlog in TODO, and that is logged; no
     * sprint is created for it. An incident whose RCA or lessons learned is blank is not moved to DONE, and
     * not into a sprint either, since {@link TicketValidator#ensureIncidentCanBeClosed} refuses that close to
     * a person too; the skip is logged instead of thrown, so the caller's change commits.
     *
     * A move to DONE publishes {@link com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent} with
     * the agent as the actor after the save, as a person's move to DONE does, so what follows a finished
     * ticket (an open run's cancellation, a DRILL ticket's completion) runs in the same transaction.
     *
     * Performs no access check: the caller is the run service, which acts for an agent assigned to the
     * ticket.
     *
     * @param ticketId     the ticket
     * @param agentUserId  the agent the move is made for, recorded in the log and the DONE event
     * @param fromStages  the stages the ticket may be in for the move, by the names of its statuses
     * @param targetStage the stage to move to; DONE only for a merged pull request
     * @return true when the ticket moved; false when it is gone, in another status, or an incident or backlog
     *         ticket left where it is as described above
     */
    boolean moveForAgentRun(UUID ticketId, UUID agentUserId, Set<AgentTicketStage> fromStages,
                            AgentTicketStage targetStage);

    /**
     * Purpose:
     * Closes an open incident that oba itself found solved, such as a Mac that passes its device rule again.
     *
     * Bigger picture:
     * No person decides this close, so the incident review records why it closed: the given texts fill the RCA and
     * the lessons learned that a person left blank, and a text a person wrote is kept. A top-level backlog ticket may
     * only be TODO, so it is first moved, without its sub-tickets, into the ACTIVE sprint of its board that started
     * first, as a merged agent pull request does; a board without an ACTIVE sprint keeps it open, which is logged.
     * The ticket's row is locked as a person's status change locks it, so no concurrent write moves it before the
     * commit. The DONE event names no actor, since no person or agent closed it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the ticket's board
     * @param ticketId       the incident ticket
     * @param rca            the root cause analysis to write when the ticket has none
     * @param lessonsLearned the lessons learned to write when the ticket has none
     * @return true when the ticket moved to DONE; false when it is gone, already DONE, carries no incident, or is
     *         left in the backlog
     */
    boolean closeResolvedIncident(UUID organizationId, UUID ticketId, String rca, String lessonsLearned);
}
