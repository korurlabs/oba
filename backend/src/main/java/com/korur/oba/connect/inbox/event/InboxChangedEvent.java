package com.korur.oba.connect.inbox.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Tells that the inbox of each named user changed inside one organization, so that whoever shows
 * those inboxes knows they are out of date.
 *
 * Bigger picture:
 * Published inside the transaction that changes the notifications. A listener acts after the
 * commit, so a change that is rolled back is never announced. The event carries only ids: a
 * listener learns whose inbox changed, not what the notification says.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param organizationId the organization whose inbox changed
 * @param userIds        the users whose inbox changed
 */
public record InboxChangedEvent(UUID organizationId, List<UUID> userIds) {

    public InboxChangedEvent {
        // The users named stay the same, also when the publisher later changes its own list.
        userIds = List.copyOf(userIds);
    }
}
