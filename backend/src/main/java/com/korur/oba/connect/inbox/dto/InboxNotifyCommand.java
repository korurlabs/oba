package com.korur.oba.connect.inbox.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.shrine.access.enums.App;

/**
 * Purpose:
 * One notice for a set of users, handed to
 * {@link com.korur.oba.connect.inbox.service.InboxService#notify}. It names who is told, by which
 * app, why, and where the notice leads.
 *
 * Bigger picture:
 * The inbox knows no producing app, so everything it stores about the source arrives here as a
 * ready value. The record accepts any value, null included, and copies nothing, so the validator
 * sees what the producer sent and can name the field that is wrong.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param organizationId the organization in which the notification is shown
 * @param actorId        the user whose action caused the notification, who never receives it; null
 *                       when the system caused it
 * @param recipientIds   the users to notify; may be empty, and may hold duplicates or the actor
 * @param app            the app the notification belongs to
 * @param kind           why the recipients are notified
 * @param subject        the title of the source as the recipients read it, stored as given
 * @param path           the in-app location the notification opens. Consumers use the path as
 *                       stored and never decode it, because a decoded path such as "/%2F%2Fhost"
 *                       can lead to another host
 */
public record InboxNotifyCommand(
        UUID organizationId,
        UUID actorId,
        Collection<UUID> recipientIds,
        App app,
        InboxNotificationKind kind,
        String subject,
        String path
) {

    /**
     * Purpose:
     * Describes the command by its ids, recipient count, app and kind, without the subject and the
     * path.
     *
     * Bigger picture:
     * The subject and the path can hold text that only the recipients may read, so they stay out of
     * every log line that prints this record.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        // Count the recipients, also when the producer gave none.
        int recipientCount = countRecipients();

        // Describe the command without the text that only the recipients may read.
        return "InboxNotifyCommand[organizationId=" + organizationId + ", actorId=" + actorId
                + ", recipients=" + recipientCount + ", app=" + app + ", kind=" + kind + "]";
    }

    private int countRecipients() {
        // Without a recipient collection the command names nobody and can still be printed.
        if (recipientIds == null) {
            return 0;
        } else {
            return recipientIds.size();
        }
    }
}
