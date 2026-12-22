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
import com.korur.oba.connect.inbox.dto.request.InboxNotificationQueryRequest;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.shrine.access.enums.App;

/**
 * Purpose:
 * Builds the query conditions that decide which {@link InboxNotification} rows a member may see.
 *
 * Bigger picture:
 * The organization, the recipient and the apps the member can open form one visibility rule, so every
 * inbox query answers for the same rows. None of them is optional: a missing value matches nothing
 * instead of showing the notifications of another organization, person or closed app. The filters of a list
 * are optional and are added to that rule, so they can only narrow it.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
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

    // Keeps every notification; stands in for a list filter the member did not set.
    private static Specification<InboxNotification> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    // Keeps the unread notifications for true, the read ones for false, and both without a value.
    private static Specification<InboxNotification> byUnreadFilter(Boolean unread) {
        if (unread == null) {
            return noOp();
        }
        if (unread) {
            return byUnread();
        }
        return (root, query, cb) -> cb.isNotNull(root.get(InboxConstant.FIELD_READ_AT));
    }

    // Keeps the notifications of this app, or of every app without a value.
    private static Specification<InboxNotification> byAppFilter(App app) {
        if (app == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(InboxConstant.FIELD_APP), app);
    }

    // Keeps the visible notifications that also pass every filter of the list request.
    public static Specification<InboxNotification> filterBy(
            UUID organizationId, UUID recipientId, List<App> accessibleApps, InboxNotificationQueryRequest request) {
        return visibleTo(organizationId, recipientId, accessibleApps)
                .and(byUnreadFilter(request.getUnread()))
                .and(byAppFilter(request.getApp()));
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
