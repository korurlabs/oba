package com.korur.oba.apps.kazan.ticket.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the native due query of the daily expiration reminder run against the Flyway-migrated PostgreSQL schema:
 * the per-ticket first reminder lead through make_interval, and the tickets the run never looks at.
 */
class TicketExpirationDueRepositoryIT extends ObaIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-20T07:00:00Z");

    @Autowired
    private TicketRepository ticketRepository;

    private UUID boardId;
    private UUID creatorId;

    @BeforeEach
    void seed() {
        UUID organizationId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "org " + organizationId);
        creatorId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", creatorId,
                creatorId + "@example.test");
        boardId = UUID.randomUUID();
        String prefix = "D" + boardId.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                boardId, "board " + prefix, prefix, "board-" + boardId, organizationId);
    }

    private UUID insertExpirationTicket(String status, boolean deleted, Duration untilExpiry, int firstReminderDays) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted,
                                           expiration_type, expires_at, expiration_first_reminder_days)
                VALUES (?, 'ticket', ?, 'EXPIRATION'::kazan_ticket_type_enum, ?::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, ?, 'CERTIFICATE'::kazan_ticket_expiration_type_enum,
                        ?, ?)
                """, id, "KEY-" + id, status, boardId, creatorId, deleted, Timestamp.from(NOW.plus(untilExpiry)),
                firstReminderDays);
        return id;
    }

    private UUID insertBugTicket() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted)
                VALUES (?, 'ticket', ?, 'BUG'::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, FALSE)
                """, id, "KEY-" + id, boardId, creatorId);
        return id;
    }

    // The database is shared, so only this test's tickets are kept, in the order the query returned them.
    private List<UUID> findDueTicketsAmong(List<UUID> ticketsOfThisTest) {
        List<UUID> dueTickets = new ArrayList<>();
        for (UUID ticketId : ticketRepository.findIdsDueForExpirationReminder(NOW)) {
            if (ticketsOfThisTest.contains(ticketId)) {
                dueTickets.add(ticketId);
            }
        }
        return dueTickets;
    }

    @Nested
    @DisplayName("findIdsDueForExpirationReminder")
    class FindIdsDueForExpirationReminder {

        @Test
        @DisplayName("An open expiration ticket whose expiry falls within its own first reminder is due, soonest first")
        void expiryWithinFirstReminder_isDueSoonestFirst() {
            // Arrange: 20 days within a 90-day lead, and exactly on a 30-day lead
            UUID withinLead = insertExpirationTicket("TODO", false, Duration.ofDays(20), 90);
            UUID onTheLead = insertExpirationTicket("IN_PROGRESS", false, Duration.ofDays(30), 30);
            UUID expired = insertExpirationTicket("TODO", false, Duration.ofDays(-2), 7);

            // Act
            List<UUID> dueTickets = findDueTicketsAmong(List.of(withinLead, onTheLead, expired));

            // Assert
            assertThat(dueTickets).containsExactly(expired, withinLead, onTheLead);
        }

        @Test
        @DisplayName("An expiry further ahead than the ticket's own first reminder is not due yet")
        void expiryBeyondFirstReminder_isNotDue() {
            // Arrange: the same 40 days ahead is beyond a 30-day lead but within a 60-day one
            UUID beyondLead = insertExpirationTicket("TODO", false, Duration.ofDays(40), 30);
            UUID withinLead = insertExpirationTicket("TODO", false, Duration.ofDays(40), 60);
            UUID justBeyondLead = insertExpirationTicket("TODO", false, Duration.ofDays(30).plusMinutes(1), 30);

            // Act
            List<UUID> dueTickets = findDueTicketsAmong(List.of(beyondLead, withinLead, justBeyondLead));

            // Assert
            assertThat(dueTickets).containsExactly(withinLead);
        }

        @Test
        @DisplayName("DONE, deleted and non-expiration tickets are never due")
        void doneDeletedOrOtherType_isNeverDue() {
            // Arrange: each would be due by its expiry alone
            UUID done = insertExpirationTicket("DONE", false, Duration.ofDays(5), 90);
            UUID deleted = insertExpirationTicket("TODO", true, Duration.ofDays(5), 90);
            UUID bug = insertBugTicket();
            UUID open = insertExpirationTicket("TODO", false, Duration.ofDays(5), 90);

            // Act
            List<UUID> dueTickets = findDueTicketsAmong(List.of(done, deleted, bug, open));

            // Assert
            assertThat(dueTickets).containsExactly(open);
        }
    }
}
