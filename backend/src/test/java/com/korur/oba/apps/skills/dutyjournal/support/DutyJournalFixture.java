package com.korur.oba.apps.skills.dutyjournal.support;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Purpose:
 * Stores entries of a duty's journal with plain SQL for the integration tests of the duty journal domain.
 *
 * Bigger picture:
 * Saving the entity always sets the current time, so only plain SQL can store an entry of a chosen time. It also
 * reaches the constraints of the database with values that application code would refuse first.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
public final class DutyJournalFixture {

    public static final String OBSERVATION = "Sample observation";
    public static final String ACTION = "Sample action";
    public static final String REASON = "Sample reason";

    private DutyJournalFixture() {
    }

    // Stores an entry with sample texts that was written at the given time and returns its id.
    public static UUID insertEntry(JdbcTemplate jdbc, UUID organizationId, UUID dutyId, UUID runId,
            Instant createdAt) {
        Timestamp entryTime = Timestamp.from(createdAt);
        return jdbc.queryForObject("""
                INSERT INTO skills.duty_journal_entries (organization_id, duty_id, run_id, observation, action, reason,
                                                       created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, organizationId, dutyId, runId, OBSERVATION, ACTION, REASON, entryTime, entryTime);
    }

    // Stores an entry with the given texts, which the database may refuse, and returns its id.
    public static UUID insertEntry(JdbcTemplate jdbc, UUID organizationId, UUID dutyId, UUID runId,
            String observation, String action, String reason) {
        return jdbc.queryForObject("""
                INSERT INTO skills.duty_journal_entries (organization_id, duty_id, run_id, observation, action, reason)
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, organizationId, dutyId, runId, observation, action, reason);
    }
}
