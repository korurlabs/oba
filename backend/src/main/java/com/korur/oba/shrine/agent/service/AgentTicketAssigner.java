package com.korur.oba.shrine.agent.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * The write agent work makes to a ticket when an agent's duty starts work on a ticket the agent made itself: the
 * agent becomes the ticket's assignee.
 *
 * Bigger picture:
 * Only Skills' start of a ticket by a duty may call it, and no controller may: it does not know who asks, and
 * assigning an agent through the ticket endpoints stays for people only. The tickets live in the ticket app (Kazan)
 * and the two apps never import each other's packages. This interface sits in shrine, which both may use, so Kazan
 * implements it as a Spring bean, {@link com.korur.oba.apps.kazan.ticket.helper.KazanAgentTicketAssigner}, and Skills
 * calls it without knowing Kazan. It is apart from {@link AgentTicketReader}, which only reads.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
public interface AgentTicketAssigner {

    /**
     * Purpose:
     * Puts an agent on a ticket the agent made itself and that never had an assignee, a removed one included.
     *
     * Bigger picture:
     * Runs only inside the caller's transaction, so the assignment and the run the caller queues are stored together
     * or not at all. It queues no run and tells nobody about the assignment; the caller queues the run itself. Every
     * refusal stores nothing.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param organizationId the organization of the ticket and the agent
     * @param ticketId       the agent's own ticket
     * @param agentUserId    the agent
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if the agent may not open Kazan in
     *         the organization
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has no such ticket,
     *         it is deleted, or the agent is not a member of the ticket's board
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException if the agent's role on the ticket's
     *         board is below MEMBER
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException if the ticket is not
     *         the agent's own, follows an earlier ticket or is or was assigned, or the user is no agent of the
     *         organization
     * @throws org.springframework.transaction.IllegalTransactionStateException if the caller has no transaction
     */
    void assignForDutyStart(UUID organizationId, UUID ticketId, UUID agentUserId);
}
