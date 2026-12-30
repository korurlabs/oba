package com.korur.oba.apps.skills.agentwork.helper.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 3. Java SDK
import java.sql.SQLException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentTicketUpdateRequestedEvent;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Agent work changes a ticket's runs, plans and pull requests without touching the ticket app's tables: it
 * asks the ticket app for the ticket's row lock through
 * {@link com.korur.oba.shrine.agent.service.AgentTicketReader#lockLive} and for moves and comments through
 * events, and relies on the ticket app handling both at once, in the caller's thread and transaction. The lock
 * has to hold until the run change ends, or a person's change of the ticket and the run change lock in opposite
 * orders; a report has to commit or roll back with the run change, or a refused run change still leaves its
 * comment on the ticket.
 *
 * These tests take the lock and publish the events the way agent work does, on the real application and
 * database, and read the outcome from the database. A handler that is missing, runs on another thread or opens
 * a transaction of its own fails them.
 */
class AgentTicketEventWiringIT extends AbstractAgentRunIT {

    private static final String LOCK_NOT_AVAILABLE = "55P03";
    private static final String COMMENT = "The run reports on its ticket";

    @Autowired
    private ApplicationEventPublisher applicationEventPublisher;

    @Autowired
    private AgentTicketReader agentTicketReader;

    private UUID organizationId;
    private String agentId;
    private String ticketId;

    @BeforeEach
    void setUpTicket() throws Exception {
        organizationId = UUID.fromString(tenant.id());
        agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        ticketId = createTicket(personId());
    }

    /**
     * The ticket app's lock taken inside a transaction that stays open locks the ticket row: another session's NOWAIT
     * lock fails with 55P03 while that transaction is open and succeeds once it has ended, so a person's change of the
     * ticket and the run change never lock in opposite orders.
     */
    @Test
    void lockLive_insideTheCallersTransaction_holdsTheTicketRowUntilThatTransactionEnds() throws Exception {
        ExecutorService executor = pool(0);
        try {
            Holder caller = hold(executor,
                    () -> agentTicketReader.lockLive(organizationId, UUID.fromString(ticketId)), true);
            try {
                DataAccessException refused = assertThrows(DataAccessException.class, this::lockTicketRowNowait,
                        "another session finds the ticket row locked while the caller's transaction is open");
                SQLException cause = assertInstanceOf(SQLException.class, refused.getMostSpecificCause());
                assertEquals(LOCK_NOT_AVAILABLE, cause.getSQLState());
            } finally {
                caller.end();
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(ticketId, lockTicketRowNowait(), "the lock ends with the caller's transaction");
    }

    /**
     * A report published inside a transaction that then fails has its comment and its move to IN_PROGRESS written in
     * that transaction before the publish returns, and the rollback removes both, so a refused run change leaves no
     * comment on the ticket.
     */
    @Test
    void updateRequested_insideATransactionThatFails_writesInThatTransactionAndLeavesNothingAfterItsRollback() {
        IllegalStateException runChangeFailure = new IllegalStateException("the run change is refused");

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> new TransactionTemplate(transactionManager).executeWithoutResult((TransactionStatus status) -> {
                    applicationEventPublisher.publishEvent(report());
                    status.flush();
                    // Read on the caller's own connection: the report is already written in its transaction.
                    assertEquals(1L, agentCommentsContaining(ticketId, agentId, COMMENT),
                            "the comment is written in the caller's transaction before the publish returns");
                    assertEquals("IN_PROGRESS", ticketStatus(ticketId),
                            "the move is made in the caller's transaction before the publish returns");
                    throw runChangeFailure;
                }));

        assertSame(runChangeFailure, thrown);
        assertEquals(0L, agentCommentsContaining(ticketId, agentId, COMMENT), "the rollback takes the comment");
        assertEquals("TODO", ticketStatus(ticketId), "the rollback takes the move");
    }

    /**
     * A report published outside any transaction has moved the ticket to IN_PROGRESS and written the agent's comment by
     * the time the publish returns.
     */
    @Test
    void updateRequested_publishedWithoutATransaction_hasMovedAndCommentedWhenThePublishReturns() {
        applicationEventPublisher.publishEvent(report());

        assertEquals("IN_PROGRESS", ticketStatus(ticketId));
        assertEquals(1L, agentCommentsContaining(ticketId, agentId, COMMENT));
    }

    /** A run's report on its ticket: the move from TODO to IN_PROGRESS and a comment, in the agent's name. */
    private AgentTicketUpdateRequestedEvent report() {
        return new AgentTicketUpdateRequestedEvent(organizationId, UUID.fromString(ticketId),
                UUID.fromString(agentId), COMMENT, AgentTicketStage.IN_PROGRESS, Set.of(AgentTicketStage.TODO));
    }

    /**
     * Locks the ticket row from a session of its own, outside any transaction of the test, and fails at once
     * instead of waiting when another transaction holds the lock.
     */
    private String lockTicketRowNowait() {
        return jdbcTemplate.queryForObject("SELECT id::text FROM kazan.tickets WHERE id = ?::uuid FOR UPDATE NOWAIT",
                String.class, ticketId);
    }
}
