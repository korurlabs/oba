package com.korur.oba.apps.kazan.ticket.entity;

// 1. Framework-level
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

// 2. Third-party
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Records that one person was emailed about one expiry of an expiration ticket at one reminder step, a row of
 * kazan.ticket_expiration_reminders. Its creation moment is when the email was queued.
 *
 * Bigger picture:
 * The daily job finds the same step due every day until the next one. An email goes out only when its row is new,
 * so each step reaches each person once per expiry, also across restarts and instances. A changed expiry is a new
 * expiresAt and is reminded about again. The ticket and the person are plain ids: the record is read by ticket id
 * and outlives no ticket, since the database deletes it with the ticket.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.apps.kazan.ticket.repository.TicketExpirationReminderRepository
 */
@Entity
@Table(name = "ticket_expiration_reminders", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class TicketExpirationReminder extends BaseEntity {

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    @Column(name = "recipient_id", nullable = false, updatable = false)
    private UUID recipientId;

    /**
     * Purpose:
     * The expiry the email was about.
     *
     * Bigger picture:
     * A changed expiry starts its reminders again, because the emails sent were about the old one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Column(name = "expires_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant expiresAt;

    /**
     * Purpose:
     * The step of the email: days before the expiry, 0 once it has expired.
     *
     * Bigger picture:
     * One email per recipient, expiry and step, so a run that repeats sends no step twice.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Column(name = "lead_days", nullable = false, updatable = false)
    private int leadDays;
}
