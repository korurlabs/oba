package com.korur.oba.connect.inbox.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.dto.response.InboxUnreadCountResponse;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.connect.inbox.event.InboxChangedEvent;
import com.korur.oba.connect.inbox.repository.InboxNotificationRepository;
import com.korur.oba.connect.inbox.service.InboxQueryService;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.connect.inbox.validator.InboxNotificationValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static com.korur.oba.connect.inbox.constant.service.InboxServiceLogConstant.*;

/**
 * Purpose:
 * Decides who of the given recipients is notified, stores their notifications, marks them as read
 * for the person who read them, and announces every change.
 *
 * Bigger picture:
 * The event is published inside the transaction that changes the rows, because a listener that
 * waits for the commit never receives an event published outside a transaction. App access is read
 * again for every request, so nobody marks a notification of an app they have lost.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
public class InboxServiceImpl implements InboxService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(InboxServiceImpl.class);

    private final InboxNotificationRepository inboxNotificationRepository;
    private final InboxNotificationValidator inboxNotificationValidator;
    private final UserQueryService userQueryService;
    private final InboxQueryService inboxQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public void notify(InboxNotifyCommand command) {
        // Record the start without a recipient count, because the list may still be missing.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, NOTIFYING_RECIPIENTS,
                command.organizationId(), command.app(), command.kind());
        // A producer's mistake shows at once, also when there is nobody to notify.
        inboxNotificationValidator.ensureNotificationIsValid(command);
        // Nobody is told about their own action, and nobody is told twice.
        List<UUID> recipients = selectRecipientsOtherThanTheActor(command);
        // Look up all recipients at once; an unknown or deleted user is not found.
        List<User> usersFound = userQueryService.getUserEntitiesByIds(recipients);
        // Only people read an inbox, so agents are left out.
        List<UUID> people = selectPeopleToNotify(recipients, usersFound);
        // Everyone gets a notification of their own, because each person reads it separately.
        List<InboxNotification> notifications = buildNotifications(command, people);
        // Keep the notifications and tell whoever shows these inboxes that they changed.
        storeAndAnnounceNotifications(command, people, notifications);
        // Record how many people were notified, to explain a notification somebody misses.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, RECIPIENTS_NOTIFIED, people.size());
    }

    @Override
    @Transactional
    public InboxUnreadCountResponse markRead(UUID organizationId, UUID userId, UUID notificationId) {
        // Record which notification is read; the log line already says by whom.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MARKING_READ, notificationId);
        // A user sees only the notifications of the apps they can open now.
        List<App> accessibleApps = findAppsTheUserCanOpen(organizationId, userId);
        // A notification the user may not see is refused as not found.
        InboxNotification notification = inboxNotificationValidator.ensureNotificationIsVisible(
                organizationId, userId, notificationId, accessibleApps);
        // Keep when it was read and tell whoever shows this inbox that it changed.
        storeAndAnnounceReading(notification);
        // The user gets back how many notifications are left to read.
        int unreadCount = inboxQueryService.countUnread(organizationId, userId);
        // Record what is left, to explain a number that looks wrong.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                MARKED_READ, notificationId, unreadCount);
        return new InboxUnreadCountResponse(unreadCount);
    }

    @Override
    @Transactional
    public InboxUnreadCountResponse markAllRead(UUID organizationId, UUID userId) {
        // Record the start; the log line already says who asks and in which organization.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MARKING_ALL_READ);
        // Notifications of an app the user cannot open stay unread, because the user never saw them.
        List<App> accessibleApps = findAppsTheUserCanOpen(organizationId, userId);
        // Keep when they were read and tell whoever shows this inbox that it changed.
        storeAndAnnounceReadingEverything(organizationId, userId, accessibleApps);
        // Count again instead of answering 0, because a notification can arrive at this moment.
        int unreadCount = inboxQueryService.countUnread(organizationId, userId);
        // Record what is left, to explain a number that looks wrong.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MARKED_ALL_READ, unreadCount);
        return new InboxUnreadCountResponse(unreadCount);
    }

    private List<UUID> selectRecipientsOtherThanTheActor(InboxNotifyCommand command) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                SELECTING_RECIPIENTS, command.recipientIds().size());
        // Keep the recipients in the given order; one named twice counts once.
        Set<UUID> recipients = new LinkedHashSet<>(command.recipientIds());
        // An empty entry names nobody, and the actor already knows what they did.
        recipients.remove(null);
        recipients.remove(command.actorId());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                RECIPIENTS_SELECTED, recipients.size());
        return new ArrayList<>(recipients);
    }

    private List<UUID> selectPeopleToNotify(List<UUID> recipients, List<User> usersFound) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                SELECTING_PEOPLE, recipients.size(), usersFound.size());
        Set<UUID> peopleFound = new HashSet<>();
        // Go through the users that still exist.
        for (User user : usersFound) {
            // Note a person; an agent reads no inbox.
            if (!AgentValidator.isAgent(user)) {
                peopleFound.add(user.getId());
            }
        }
        // The lookup promises no order, so the order the producer gave decides.
        List<UUID> people = new ArrayList<>(recipients);
        people.retainAll(peopleFound);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, PEOPLE_SELECTED, people.size());
        return people;
    }

    private List<InboxNotification> buildNotifications(InboxNotifyCommand command,
                                                       List<UUID> people) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, BUILDING_NOTIFICATIONS, people.size());
        List<InboxNotification> notifications = new ArrayList<>();
        // Write the same notice for every person; without a time of reading it starts unread.
        for (UUID person : people) {
            notifications.add(InboxNotification.builder()
                    .organizationId(command.organizationId())
                    .recipientId(person)
                    .actorId(command.actorId())
                    .app(command.app())
                    .kind(command.kind())
                    .subject(command.subject())
                    .path(command.path())
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                NOTIFICATIONS_BUILT, notifications.size());
        return notifications;
    }

    private void storeAndAnnounceNotifications(InboxNotifyCommand command, List<UUID> people,
                                               List<InboxNotification> notifications) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                STORING_NOTIFICATIONS, notifications.size());
        // With nobody left to notify no inbox changes, so there is nothing to announce either.
        if (notifications.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, NO_RECIPIENT_LEFT,
                    command.organizationId(), command.app(), command.kind());
            return;
        }
        inboxNotificationRepository.saveAll(notifications);
        // Announce within the transaction, because an after-commit listener needs one.
        applicationEventPublisher.publishEvent(
                new InboxChangedEvent(command.organizationId(), people));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, NOTIFICATIONS_CREATED,
                command.organizationId(), command.app(), command.kind(), notifications.size());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                NOTIFICATIONS_STORED, notifications.size());
    }

    private List<App> findAppsTheUserCanOpen(UUID organizationId, UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FINDING_OPEN_APPS);
        // The membership decides which apps the user can open in this organization.
        Optional<OrganizationMember> membership =
                organizationMemberQueryService.findMember(organizationId, userId);
        // Without a membership no app is accessible.
        List<App> accessibleApps =
                appAccessQueryService.listAccessibleApps(membership.orElse(null));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                OPEN_APPS_FOUND, accessibleApps.size());
        return accessibleApps;
    }

    private void storeAndAnnounceReading(InboxNotification notification) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                STORING_READING, notification.getId());
        // The first read time stays, and an inbox that does not change is not announced.
        if (notification.getReadAt() != null) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    ALREADY_READ, notification.getId());
            return;
        }
        notification.setReadAt(Instant.now(clock));
        // Write at once, so the count that follows no longer includes this notification.
        inboxNotificationRepository.saveAndFlush(notification);
        // Announce within the transaction, because an after-commit listener needs one.
        applicationEventPublisher.publishEvent(new InboxChangedEvent(
                notification.getOrganizationId(), List.of(notification.getRecipientId())));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                NOTIFICATION_READ, notification.getId());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                READING_STORED, notification.getId());
    }

    private void storeAndAnnounceReadingEverything(UUID organizationId, UUID userId,
                                                   List<App> accessibleApps) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                STORING_READING_EVERYTHING, accessibleApps.size());
        // Without an app to open the user sees no notification, so the database is not asked.
        if (accessibleApps.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, NO_OPEN_APP);
            return;
        }
        int notificationsRead = inboxNotificationRepository.markAllRead(
                organizationId, userId, accessibleApps, Instant.now(clock));
        // An inbox without unread notifications does not change, so there is nothing to announce.
        if (notificationsRead == 0) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, NOTHING_UNREAD);
            return;
        }
        // Announce within the transaction, because an after-commit listener needs one.
        applicationEventPublisher.publishEvent(
                new InboxChangedEvent(organizationId, List.of(userId)));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                ALL_NOTIFICATIONS_READ, notificationsRead);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                READING_EVERYTHING_STORED, notificationsRead);
    }
}
