package com.korur.oba.connect.inbox.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.dto.response.InboxUnreadCountResponse;

/**
 * Purpose:
 * Puts notifications in the inbox of the people a producing app wants to tell something, and marks
 * them as read for the person who read them.
 *
 * Bigger picture:
 * Every app uses this one entry point to notify, so the inbox needs to know none of them. A user
 * marks only their own notifications as read, and only those of the apps they can open now.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public interface InboxService {

    /**
     * Purpose:
     * Stores one unread notification per recipient and announces them with one
     * {@link com.korur.oba.connect.inbox.event.InboxChangedEvent}. The actor, agents, duplicates
     * and unknown or deleted users get none.
     *
     * Bigger picture:
     * The producer answers for what is not checked here:
     * - The recipients are active members of the organization with access to the app who may read
     *   the source, because the user lookup is not limited to an organization.
     * - The actor is the authenticated user who acted in that organization, or null for the system.
     * - It calls from an after-commit listener that is also
     *   {@link org.springframework.scheduling.annotation.Async} on the executor
     *   {@link com.korur.oba.connect.inbox.constant.InboxConstant#EXECUTOR_BEAN_NAME}, because a
     *   synchronous one can join the completed transaction and lose the rows.
     * - A call inside its own transaction rolls that transaction back when the validation fails.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param command who is notified, by which app, why, and where the notification leads
     * @throws IllegalArgumentException when a field is missing, too long or malformed
     */
    void notify(InboxNotifyCommand command);

    /**
     * Purpose:
     * Marks one notification of the user as read and announces it with one
     * {@link com.korur.oba.connect.inbox.event.InboxChangedEvent}.
     *
     * Bigger picture:
     * A notification that was already read keeps its first read time and is not announced again, so
     * a repeated request is harmless.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param userId         the user who read the notification
     * @param notificationId the notification that was read
     * @return how many notifications the user has left to read
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         INB_NOT_001 when the user can see no notification with the ID
     */
    InboxUnreadCountResponse markRead(UUID organizationId, UUID userId, UUID notificationId);

    /**
     * Purpose:
     * Marks every unread notification the user can see as read and announces them together with one
     * {@link com.korur.oba.connect.inbox.event.InboxChangedEvent}.
     *
     * Bigger picture:
     * Notifications of an app the user can no longer open stay unread, because the user never saw
     * them. When nothing was unread, nothing is announced.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param userId         the user who read everything
     * @return how many notifications the user has left to read; above 0 only when one arrives at
     *         the same moment
     */
    InboxUnreadCountResponse markAllRead(UUID organizationId, UUID userId);
}
