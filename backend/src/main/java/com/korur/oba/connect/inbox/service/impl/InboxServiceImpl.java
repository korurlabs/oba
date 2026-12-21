package com.korur.oba.connect.inbox.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.connect.inbox.event.InboxChangedEvent;
import com.korur.oba.connect.inbox.repository.InboxNotificationRepository;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.connect.inbox.validator.InboxNotificationValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static com.korur.oba.connect.inbox.constant.service.InboxServiceLogConstant.*;

/**
 * Purpose:
 * Decides who of the given recipients is notified, stores their notifications and announces them.
 *
 * Bigger picture:
 * The event is published inside the transaction that stores the rows, because a listener that
 * waits for the commit never receives an event published outside a transaction.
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
    private final ApplicationEventPublisher applicationEventPublisher;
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
}
