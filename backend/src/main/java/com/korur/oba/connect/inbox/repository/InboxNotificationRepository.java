package com.korur.oba.connect.inbox.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.shrine.access.enums.App;

/**
 * Repository interface for {@link InboxNotification} entity database operations.
 *
 * Lists of a user's notifications are filtered through Specifications, so every read can be
 * limited to the recipient and the organization of the request.
 */
@Repository
public interface InboxNotificationRepository
        extends JpaRepository<InboxNotification, UUID>, JpaSpecificationExecutor<InboxNotification> {

    /**
     * Purpose:
     * Marks every unread notification the recipient may see as read.
     *
     * Bigger picture:
     * Only the recipient's own rows in one organization, from the apps they can open now, are changed,
     * and a notification that was already read keeps its read time. A bulk update bypasses auditing, so
     * the query sets updatedAt itself.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param recipientId    the user whose notifications are read
     * @param accessibleApps the apps the user can open now
     * @param readAt         the time of the change
     * @return the number of notifications marked as read
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE InboxNotification n SET n.readAt = :readAt, n.updatedAt = :readAt "
            + "WHERE n.organizationId = :organizationId AND n.recipientId = :recipientId "
            + "AND n.app IN :accessibleApps AND n.readAt IS NULL")
    int markAllRead(@Param("organizationId") UUID organizationId, @Param("recipientId") UUID recipientId,
            @Param("accessibleApps") Collection<App> accessibleApps, @Param("readAt") Instant readAt);
}
