package com.korur.oba.apps.kazan.ticket.entity.embedded;

// 1. Framework-level
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

// 2. Third-party
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;

/**
 * What makes a ticket an expiration: what expires, when, how early its people are reminded, how often it renews,
 * the asset that expires and the expiration ticket it follows up. Null on every ticket that is not of type
 * EXPIRATION: Hibernate loads an embedded value whose columns are all null as null, and the checks on the tickets
 * table keep the type, the expiry and the first reminder set exactly on an EXPIRATION ticket and the other fields
 * empty on any other ticket.
 *
 * The asset and the previous ticket are plain ids, not relations, so loading a ticket adds no join. The board,
 * the assignees and the reviewers who receive the reminders are the ticket's own.
 */
@Embeddable
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TicketExpiration {

    /**
     * What expires, which tells the renewal work apart.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "expiration_type", nullable = true)
    private TicketExpirationType type;

    /**
     * The moment the thing expires, in UTC. A day picked in a client is the end of that day in the viewer's zone,
     * so the expiry shows as the picked day to that viewer.
     */
    @Column(name = "expires_at", nullable = true)
    private Instant expiresAt;

    /**
     * Days before the expiry that the first reminder goes out, 1 to 365. The fixed steps closer to the expiry
     * follow it.
     */
    @Column(name = "expiration_first_reminder_days", nullable = true)
    private Integer firstReminderDays;

    /**
     * Months from this expiry to the next one after a renewal, 1 to 120; null for a one-off expiry, which opens no
     * next ticket when it is done.
     */
    @Column(name = "expiration_renewal_months", nullable = true)
    private Integer renewalMonths;

    /**
     * The compliance asset of the ticket's organization that expires; optional.
     */
    @Column(name = "expiration_asset_id", nullable = true)
    private UUID assetId;

    /**
     * The expiration ticket whose completion opened this one; null on the first ticket of a series. Set only when
     * the next expiration ticket is opened, so the chain of tickets stays the renewal history.
     */
    @Column(name = "expiration_previous_ticket_id", nullable = true, updatable = false)
    private UUID previousTicketId;
}
