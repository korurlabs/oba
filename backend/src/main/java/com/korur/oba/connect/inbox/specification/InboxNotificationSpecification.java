package com.korur.oba.connect.inbox.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.Predicate;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.shrine.access.enums.App;

/**
 * Purpose:
 * Builds the query conditions that decide which {@link InboxNotification} rows a member may see.
 *
 * Bigger picture:
 * The organization, the recipient and the apps the member can open form one visibility rule, so every
 * inbox query answers for the same rows. None of them is optional: a missing value matches nothing
 * instead of showing the notifications of another organization, person or closed app.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class InboxNotificationSpecification {

    private InboxNotificationSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    // Keeps the recipient's own notifications in one organization, from the apps they can open.
    private static Specification<InboxNotification> visibleTo(
            UUID organizationId, UUID recipientId, List<App> accessibleApps) {
        return (root, query, cb) -> {
            Predicate inOrganization = cb.equal(root.get(InboxConstant.FIELD_ORGANIZATION_ID), organizationId);
            Predicate forRecipient = cb.equal(root.get(InboxConstant.FIELD_RECIPIENT_ID), recipientId);
            Predicate fromAccessibleApp;
            if (accessibleApps == null || accessibleApps.isEmpty()) {
                // A member without any app sees nothing, so this condition is never left out.
                fromAccessibleApp = cb.disjunction();
            } else {
                fromAccessibleApp = root.get(InboxConstant.FIELD_APP).in(accessibleApps);
            }
            return cb.and(inOrganization, forRecipient, fromAccessibleApp);
        };
    }

    // Keeps the one notification with this id.
    private static Specification<InboxNotification> byId(UUID notificationId) {
        return (root, query, cb) -> cb.equal(root.get(InboxConstant.FIELD_ID), notificationId);
    }

    // Keeps the notifications the recipient has not read yet.
    private static Specification<InboxNotification> byUnread() {
        return (root, query, cb) -> cb.isNull(root.get(InboxConstant.FIELD_READ_AT));
    }

    // Keeps the visible notifications that are still unread.
    public static Specification<InboxNotification> unreadVisibleTo(
            UUID organizationId, UUID recipientId, List<App> accessibleApps) {
        return visibleTo(organizationId, recipientId, accessibleApps)
                .and(byUnread());
    }

    // Keeps the notification with this id only when the recipient may see it.
    public static Specification<InboxNotification> visibleById(
            UUID notificationId, UUID organizationId, UUID recipientId, List<App> accessibleApps) {
        return visibleTo(organizationId, recipientId, accessibleApps)
                .and(byId(notificationId));
    }
}
