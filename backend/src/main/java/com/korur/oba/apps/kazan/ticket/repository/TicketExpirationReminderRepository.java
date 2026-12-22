package com.korur.oba.apps.kazan.ticket.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.TicketExpirationReminder;

/**
 * Purpose:
 * Records the reminder emails sent about the expiries of expiration tickets.
 *
 * Bigger picture:
 * An email goes out only when its row is new, so each step reaches each person once per expiry.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface TicketExpirationReminderRepository extends JpaRepository<TicketExpirationReminder, UUID>,
        JpaSpecificationExecutor<TicketExpirationReminder> {

    /**
     * Purpose:
     * Records a reminder unless it was recorded before.
     *
     * Bigger picture:
     * A concurrent insert of the same reminder waits for the other transaction and then records nothing, so two
     * instances running the daily job send the reminder once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the ticket's board
     * @param ticketId       the expiration ticket
     * @param recipientId    the person emailed
     * @param expiresAt      the expiry the reminder is about
     * @param leadDays       the step: days before the expiry, 0 once expired
     * @return 1 when the reminder was recorded now, 0 when it was recorded before
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.ticket_expiration_reminders
                (id, organization_id, ticket_id, recipient_id, expires_at, lead_days, created_at, updated_at)
            VALUES (gen_random_uuid(), :organizationId, :ticketId, :recipientId, :expiresAt, :leadDays, now(), now())
            ON CONFLICT ON CONSTRAINT ticket_expiration_reminders_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("organizationId") UUID organizationId,
                       @Param("ticketId") UUID ticketId,
                       @Param("recipientId") UUID recipientId,
                       @Param("expiresAt") Instant expiresAt,
                       @Param("leadDays") int leadDays);

    /**
     * Purpose:
     * Reads every reminder sent for a ticket, newest first.
     *
     * Bigger picture:
     * The ticket's reminders read shows them all, also those of an earlier expiry, and works out from them which
     * steps of the current expiry are still ahead. The id breaks a tie between reminders queued in the same moment,
     * so the order is stable.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param ticketId the expiration ticket
     * @return the reminders, newest first
     */
    List<TicketExpirationReminder> findByTicketIdOrderByCreatedAtDescIdDesc(UUID ticketId);
}
