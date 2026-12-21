package com.korur.oba.connect.inbox.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;

/**
 * Purpose:
 * Puts notifications in the inbox of the people a producing app wants to tell something.
 *
 * Bigger picture:
 * Every app uses this one entry point, so the inbox needs to know none of them.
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
}
