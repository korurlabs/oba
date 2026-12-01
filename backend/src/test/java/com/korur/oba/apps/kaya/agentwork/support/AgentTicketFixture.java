package com.korur.oba.apps.kaya.agentwork.support;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 3. Java SDK
import java.util.UUID;

/**
 * Stores Kaya's copy of a ticket for a test that writes agent work straight into the tables: a run, a plan or a
 * pull request names its ticket through the copy, so the copy has to exist first. The copy has no assignee rows,
 * like the copy of a ticket whose agent was unassigned.
 */
public final class AgentTicketFixture {

    private AgentTicketFixture() {
    }

    /** Copies the ticket from the ticket app's table; a ticket that already has a copy keeps it. */
    public static void copyOf(JdbcTemplate jdbc, UUID ticketId) {
        jdbc.update("""
                INSERT INTO kaya.agent_tickets (ticket_id, ticket_key, title, description, stage, organization_id,
                                                board_id)
                SELECT t.id, t.key, t.title, t.description, t.status::text::kaya_agent_ticket_stage_enum,
                       b.organization_id, t.board_id
                FROM kazan.tickets t
                JOIN kazan.boards b ON b.id = t.board_id
                WHERE t.id = ?
                ON CONFLICT (ticket_id) DO NOTHING
                """, ticketId);
    }
}
