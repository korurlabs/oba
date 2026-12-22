package com.korur.oba.apps.kazan.ticket.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.TicketExpirationReminder;
import com.korur.oba.apps.kazan.ticket.repository.TicketExpirationReminderRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the once-only reminder insert and the ticket_expiration_reminders rules against the Flyway-migrated
 * PostgreSQL schema.
 */
class TicketExpirationReminderRepositoryIT extends ObaIntegrationTest {

    private static final Instant EXPIRES_AT = Instant.parse("2027-03-31T21:59:59.999Z");

    @Autowired
    private TicketExpirationReminderRepository ticketExpirationReminderRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private UUID organizationId;
    private UUID assigneeId;
    private UUID reviewerId;
    private UUID ticketId;

    @BeforeEach
    void seed() {
        organizationId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "org " + organizationId);
        assigneeId = insertUser();
        reviewerId = insertUser();
        UUID boardId = UUID.randomUUID();
        String prefix = "R" + boardId.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                boardId, "board " + prefix, prefix, "board-" + boardId, organizationId);
        ticketId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted,
                                           expiration_type, expires_at, expiration_first_reminder_days)
                VALUES (?, 'ticket', ?, 'EXPIRATION'::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, FALSE, 'CERTIFICATE'::kazan_ticket_expiration_type_enum,
                        ?, 90)
                """, ticketId, "KEY-" + ticketId, boardId, assigneeId, Timestamp.from(EXPIRES_AT));
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        return id;
    }

    private int insert(UUID recipientId, Instant expiresAt, int leadDays) {
        Integer inserted = new TransactionTemplate(transactionManager).execute(status ->
                ticketExpirationReminderRepository.insertIfAbsent(organizationId, ticketId, recipientId, expiresAt,
                        leadDays));
        return inserted;
    }

    // The database is shared, so only this test's ticket is read.
    private List<TicketExpirationReminder> findRemindersOfTicket() {
        List<TicketExpirationReminder> reminders = new ArrayList<>();
        for (TicketExpirationReminder reminder : ticketExpirationReminderRepository.findAll()) {
            if (reminder.getTicketId().equals(ticketId)) {
                reminders.add(reminder);
            }
        }
        return reminders;
    }

    @Nested
    @DisplayName("insertIfAbsent")
    class InsertIfAbsent {

        @Test
        @DisplayName("A reminder is recorded once per ticket, expiry, step and recipient")
        void sameReminder_isRecordedOnce() {
            // Act
            int first = insert(assigneeId, EXPIRES_AT, 30);
            int second = insert(assigneeId, EXPIRES_AT, 30);

            // Assert
            assertEquals(1, first);
            assertEquals(0, second);
        }

        @Test
        @DisplayName("Another step, recipient or expiry is a reminder of its own")
        void otherKey_isRecorded() {
            // Arrange
            insert(assigneeId, EXPIRES_AT, 30);

            // Act
            int otherStep = insert(assigneeId, EXPIRES_AT, 7);
            int otherRecipient = insert(reviewerId, EXPIRES_AT, 30);
            int movedExpiry = insert(assigneeId, EXPIRES_AT.plusSeconds(86_400L), 30);

            // Assert
            assertEquals(1, otherStep);
            assertEquals(1, otherRecipient);
            assertEquals(1, movedExpiry);
        }

        @Test
        @DisplayName("The recorded row reads back as the entity")
        void recordedRow_readsBack() {
            // Act
            insert(reviewerId, EXPIRES_AT, 0);

            // Assert
            List<TicketExpirationReminder> reminders = findRemindersOfTicket();
            assertEquals(1, reminders.size());
            TicketExpirationReminder reminder = reminders.get(0);
            assertEquals(organizationId, reminder.getOrganizationId());
            assertEquals(reviewerId, reminder.getRecipientId());
            assertEquals(EXPIRES_AT, reminder.getExpiresAt());
            assertEquals(0, reminder.getLeadDays());
        }
    }

    @Nested
    @DisplayName("ticket_expiration_reminders rules")
    class SchemaRules {

        @Test
        @DisplayName("A negative step is refused")
        void negativeStep_isRefused() {
            // Act and Assert
            assertThrows(DataIntegrityViolationException.class, () -> insert(assigneeId, EXPIRES_AT, -1));
        }
    }
}
