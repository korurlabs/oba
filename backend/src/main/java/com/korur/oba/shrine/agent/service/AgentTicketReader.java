package com.korur.oba.shrine.agent.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.dto.AgentTicketOrigin;
import com.korur.oba.shrine.agent.dto.AgentTicketView;

/**
 * The reads of a ticket that agent work makes: whether the ticket is live, its text and stage, its board,
 * the agents assigned to it and where it comes from.
 *
 * Agent work (Skills) runs an agent on a ticket of the ticket app (Kazan), and the two apps never import each
 * other's packages. This interface sits in shrine, which both may use, so Kazan implements it as a Spring
 * bean, {@link com.korur.oba.apps.kazan.ticket.helper.KazanAgentTicketReader}, and Skills calls it without
 * knowing Kazan. Both apps share one database and one transaction, so every read sees the ticket as it is
 * now, a change made earlier in the same transaction included, and agent work keeps no ticket data of its
 * own.
 *
 * Skills reads through it when it queues and starts a run
 * ({@link com.korur.oba.apps.skills.agentwork.service.impl.AgentRunServiceImpl}), serves the brief and the
 * push rules of a run ({@link com.korur.oba.apps.skills.agentwork.service.impl.AgentRunQueryServiceImpl}),
 * ends orphaned runs ({@link com.korur.oba.apps.skills.agentwork.service.impl.AgentRunSweepServiceImpl}),
 * shows a ticket's runs and the list of runs
 * ({@link com.korur.oba.apps.skills.agentwork.service.impl.AgentWorkQueryServiceImpl}), names the ticket of an
 * agent plan ({@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl}), names the ticket of a
 * recorded session ({@link com.korur.oba.apps.skills.agentwork.listener.AgentRunSessionListener}) and locks
 * the ticket before it changes a run
 * ({@link com.korur.oba.apps.skills.agentwork.helper.AgentTicketLock}). Kazan's pull request approval reads the
 * key of an agent pull request's ticket through {@link #findAllByIds} as well
 * ({@link com.korur.oba.apps.kazan.pullrequestapproval.service.impl.PullRequestRunLinkQueryServiceImpl}), since
 * that read still names a ticket deleted since.
 *
 * Every method is scoped by organization, so a ticket of another organization reads as unknown. Reads that
 * gate new work leave deleted tickets out; only {@link #findAllByIds} includes them, so a run of a deleted
 * ticket still names the ticket it worked on.
 */
public interface AgentTicketReader {

    /**
     * Locks the ticket's row until the caller's transaction ends and answers whether the ticket is live.
     * Agent work calls it before it locks a run, a plan or a pull request of the ticket, because the ticket
     * app takes the ticket row first when a person changes the ticket and then cancels its runs; taking the
     * rows in the same order keeps a person's change and an agent's call from waiting on each other in a
     * circle. Nobody can delete the ticket while the lock holds, so the answer stays true until the commit.
     *
     * Must run inside the caller's read-write transaction: a lock outside one would end at once, and the
     * database refuses a lock in a read-only one.
     *
     * @param organizationId the organization the run belongs to
     * @param ticketId       the ticket
     * @return true when the ticket exists in the organization and is not deleted; false otherwise, and then
     *         nothing is locked
     */
    boolean lockLive(UUID organizationId, UUID ticketId);

    /**
     * Reads a ticket that is not deleted.
     *
     * @param organizationId the organization the caller acts in
     * @param ticketId       the ticket, may be null for a run whose ticket row was removed
     * @return the ticket while it exists in the organization and is not deleted; empty for a null id
     */
    Optional<AgentTicketView> findLive(UUID organizationId, UUID ticketId);

    /**
     * Purpose:
     * Reads who made a ticket that is not deleted, when, whether anyone is or was assigned to it and
     * whether it follows an earlier ticket.
     *
     * Bigger picture:
     * Tells whether a ticket is an agent's own and never had an assignee, before an agent is put on it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param organizationId the organization the caller acts in
     * @param ticketId       the ticket, may be null
     * @return the origin while the ticket exists in the organization and is not deleted; empty for a null id
     */
    Optional<AgentTicketOrigin> findOrigin(UUID organizationId, UUID ticketId);

    /**
     * Reads several tickets in one query, deleted ones included, for a list of runs that names the ticket
     * each run worked on, also a ticket deleted since.
     *
     * @param organizationId the organization of the runs
     * @param ticketIds      the tickets; may be empty
     * @return the ticket per id; a ticket of another organization or whose row was removed has no entry
     */
    Map<UUID, AgentTicketView> findAllByIds(UUID organizationId, Collection<UUID> ticketIds);

    /**
     * Reads the agents among a ticket's assignees. People assigned to the ticket are left out, and so is an
     * agent of another organization.
     *
     * @param organizationId the organization of the ticket and its agents
     * @param ticketId       the ticket
     * @return the agents assigned to the ticket; empty for an unknown ticket
     */
    List<UUID> findAssignedAgentIds(UUID organizationId, UUID ticketId);

    /**
     * Finds the ticket a person names by its board, so a ticket of another board reads as unknown.
     *
     * @param organizationId the organization of the request
     * @param boardId        the board the request names
     * @param ticketId       the ticket
     * @return the ticket while it is not deleted and sits on that board of that organization
     */
    default Optional<AgentTicketView> findLiveOnBoard(UUID organizationId, UUID boardId, UUID ticketId) {
        return findLive(organizationId, ticketId)
                .filter((AgentTicketView ticket) -> boardId.equals(ticket.boardId()));
    }

    /**
     * Whether an agent is still among a ticket's assignees, which a start and the sweep of orphaned runs
     * check.
     *
     * @param organizationId the organization of the ticket and the agent
     * @param ticketId       the ticket
     * @param agentUserId    the agent
     * @return true when the agent is assigned to the ticket
     */
    default boolean isAgentAssigned(UUID organizationId, UUID ticketId, UUID agentUserId) {
        return findAssignedAgentIds(organizationId, ticketId).contains(agentUserId);
    }
}
