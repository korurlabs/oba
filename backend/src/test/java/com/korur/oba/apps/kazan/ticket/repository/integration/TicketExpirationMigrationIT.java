package com.korur.oba.apps.kazan.ticket.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Proves the checks of V1_2_238 and V1_2_239 on the expiration fields of a ticket, on the schema the application
 * runs on: an EXPIRATION ticket stores its full details, a partial set is refused, every expiration field is
 * refused on another ticket type, and the first reminder and renewal interval stay inside their ranges.
 */
class TicketExpirationMigrationIT extends ObaIntegrationTest {

    private static final Timestamp EXPIRES_AT = Timestamp.from(Instant.parse("2027-03-31T21:59:59.999Z"));

    private UUID organizationId;
    private UUID userId;
    private UUID boardId;
    private UUID assetId;

    @BeforeEach
    void seed() {
        organizationId = insertOrganization();
        userId = insertUser();
        boardId = insertBoard();
        assetId = insertAsset();
    }

    @Test
    @DisplayName("An EXPIRATION ticket with every expiration field set is stored")
    void validExpirationRow_isStored() {
        // Arrange: a first ticket for the successor to follow up
        UUID previousId = insertTicket("EXPIRATION", "CERTIFICATE", EXPIRES_AT, 90, 12, assetId, null);

        // Act: store the successor with all six fields
        UUID id = insertTicket("EXPIRATION", "CERTIFICATE", EXPIRES_AT, 90, 12, assetId, previousId);

        // Assert: the row holds its details
        Integer firstReminderDays = jdbcTemplate.queryForObject(
                "SELECT expiration_first_reminder_days FROM kazan.tickets WHERE id = ?", Integer.class, id);
        assertEquals(90, firstReminderDays);
    }

    @Test
    @DisplayName("An EXPIRATION ticket without its type, expiry or first reminder is refused")
    void partialExpirationDetails_areRefused() {
        // Act and Assert: each required field left out on its own is refused
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("EXPIRATION", null, EXPIRES_AT, 90, null, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("EXPIRATION", "DOMAIN", null, 90, null, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("EXPIRATION", "DOMAIN", EXPIRES_AT, null, null, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("EXPIRATION", null, null, null, null, null, null));
    }

    @Test
    @DisplayName("Every expiration field is refused on a ticket of another type")
    void expirationDetailsOnAnotherType_areRefused() {
        // Arrange: a ticket a successor could point to
        UUID previousId = insertTicket("EXPIRATION", "LICENSE", EXPIRES_AT, 30, null, null, null);

        // Act and Assert: the full set and each field alone are refused on a FEATURE ticket
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", "LICENSE", EXPIRES_AT, 30, null, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", "LICENSE", null, null, null, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", null, EXPIRES_AT, null, null, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", null, null, 30, null, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", null, null, null, 12, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", null, null, null, null, assetId, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", null, null, null, null, null, previousId));
        insertTicket("FEATURE", null, null, null, null, null, null);
    }

    @Test
    @DisplayName("The first reminder stays within 1 to 365 days and the renewal within 1 to 120 months")
    void reminderAndRenewalOutsideTheirRanges_areRefused() {
        // Act and Assert: the bounds are stored, one past them is refused
        insertTicket("EXPIRATION", "CONTRACT", EXPIRES_AT, 1, 1, null, null);
        insertTicket("EXPIRATION", "CONTRACT", EXPIRES_AT, 365, 120, null, null);
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("EXPIRATION", "CONTRACT", EXPIRES_AT, 0, null, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("EXPIRATION", "CONTRACT", EXPIRES_AT, 366, null, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("EXPIRATION", "CONTRACT", EXPIRES_AT, 90, 0, null, null));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("EXPIRATION", "CONTRACT", EXPIRES_AT, 90, 121, null, null));
    }

    @Test
    @DisplayName("The expiration type enum holds exactly the eight types in order")
    void expirationTypeEnum_holdsTheEightTypes() {
        // Act: read the labels of the enum
        List<String> labels = jdbcTemplate.queryForList(
                "SELECT e.enumlabel FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid WHERE t.typname = 'kazan_ticket_expiration_type_enum' ORDER BY e.enumsortorder",
                String.class);

        // Assert: the values equal the Java enum
        assertEquals(List.of("CERTIFICATE", "DOMAIN", "CREDENTIAL", "SUBSCRIPTION", "LICENSE", "CONTRACT",
                "WARRANTY", "OTHER"), labels);
    }

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id, "org " + id);
        return id;
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        return id;
    }

    private UUID insertBoard() {
        UUID id = UUID.randomUUID();
        String prefix = "T" + id.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                id, "board " + prefix, prefix, "board-" + id, organizationId);
        return id;
    }

    private UUID insertAsset() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.compliance_assets (id, organization_id, name, category, source, "
                + "discovery_status, resource_type, external_id, first_seen_at, last_seen_at) "
                + "VALUES (?, ?, 'oba', 'SOFTWARE', 'GITHUB', 'NEW', 'GITHUB_REPOSITORY', ?, now(), now())",
                id, organizationId, id.toString());
        return id;
    }

    private UUID insertTicket(String type, String expirationType, Timestamp expiresAt, Integer firstReminderDays,
                              Integer renewalMonths, UUID expirationAssetId, UUID previousTicketId) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted,
                                           expiration_type, expires_at, expiration_first_reminder_days,
                                           expiration_renewal_months, expiration_asset_id, expiration_previous_ticket_id)
                VALUES (?, 'ticket', ?, ?::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, FALSE, ?::kazan_ticket_expiration_type_enum, ?, ?, ?, ?, ?)
                """, id, "KEY-" + id, type, boardId, userId, expirationType, expiresAt, firstReminderDays,
                renewalMonths, expirationAssetId, previousTicketId);
        return id;
    }
}
