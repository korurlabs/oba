package com.korur.oba.connect.inbox.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.service.InboxQueryServiceLogConstant;
import com.korur.oba.connect.inbox.dto.response.InboxActorResponse;
import com.korur.oba.connect.inbox.dto.response.InboxNotificationResponse;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.mapper.UserFullNameMapper;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Builds the responses of inbox notifications, with the name of the person who caused each one.
 *
 * Bigger picture:
 * The names of a whole page are read through {@link UserQueryService} in one lookup, never once per
 * notification. Call it inside a transaction, so the names are read in the same state as the notifications.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class InboxNotificationMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(InboxNotificationMapper.class);

    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Maps notifications to their responses, in the given order.
     *
     * Bigger picture:
     * An actor whose account was deleted is not found, so the response keeps their id without a name.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param notifications the notifications
     * @return one response per notification
     */
    public List<InboxNotificationResponse> toListResponses(List<InboxNotification> notifications) {
        // Record the start with the number only; a subject, path or name does not belong in a log.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, InboxQueryServiceLogConstant.NOTIFICATIONS_MAPPING,
                notifications.size());
        // One person can cause several notifications, so each is looked up only once.
        List<UUID> actors = selectActors(notifications);
        // Read the names of all of them together.
        Map<UUID, String> actorNames = findActorNames(actors);
        // Put together what the member sees for each notification.
        List<InboxNotificationResponse> responses = buildResponses(notifications, actorNames);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, InboxQueryServiceLogConstant.NOTIFICATIONS_MAPPED,
                responses.size(), actors.size());
        return responses;
    }

    // The people who caused the notifications, each once, in the order first seen.
    private List<UUID> selectActors(List<InboxNotification> notifications) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, InboxQueryServiceLogConstant.ACTORS_SELECTING,
                notifications.size());
        Set<UUID> actors = new LinkedHashSet<>();
        // Look at every notification of the page.
        for (InboxNotification notification : notifications) {
            // A notification the system caused has no actor to look up.
            if (notification.getActorId() != null) {
                actors.add(notification.getActorId());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, InboxQueryServiceLogConstant.ACTORS_SELECTED,
                actors.size());
        return new ArrayList<>(actors);
    }

    // The name of each person found; one without a filled-in name has null, never their email.
    private Map<UUID, String> findActorNames(List<UUID> actors) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, InboxQueryServiceLogConstant.ACTOR_NAMES_FINDING,
                actors.size());
        Map<UUID, String> actorNames = new HashMap<>();
        // Without an actor there is no name to read, so the database is not asked.
        if (actors.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, InboxQueryServiceLogConstant.NO_ACTOR_TO_NAME);
            return actorNames;
        }
        // Note the name of every person who still has an account.
        for (User actor : userQueryService.getUserEntitiesByIds(actors)) {
            UserProfile profile = actor.getProfile();
            // The profile is null when none of its columns holds a value; that person has no name.
            if (profile != null) {
                // No email is passed on, because guests read these names.
                actorNames.put(actor.getId(),
                        UserFullNameMapper.fullNameOf(profile.getFirstName(), profile.getLastName(), null));
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, InboxQueryServiceLogConstant.ACTOR_NAMES_FOUND,
                actorNames.size());
        return actorNames;
    }

    // One response per notification, in the given order, so the list stays sorted as it was read.
    private List<InboxNotificationResponse> buildResponses(List<InboxNotification> notifications,
                                                           Map<UUID, String> actorNames) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, InboxQueryServiceLogConstant.RESPONSES_BUILDING,
                notifications.size(), actorNames.size());
        List<InboxNotificationResponse> responses = new ArrayList<>();
        // Describe every notification of the page.
        for (InboxNotification notification : notifications) {
            InboxActorResponse actor = null;
            // Keep the id of an actor without a known name, so the client can still tell a person from the system.
            if (notification.getActorId() != null) {
                actor = InboxActorResponse.builder()
                        .id(notification.getActorId())
                        .displayName(actorNames.get(notification.getActorId()))
                        .build();
            }
            responses.add(InboxNotificationResponse.builder()
                    .id(notification.getId())
                    .app(notification.getApp())
                    .kind(notification.getKind())
                    .subject(notification.getSubject())
                    .path(notification.getPath())
                    .actor(actor)
                    .createdAt(notification.getCreatedAt())
                    .readAt(notification.getReadAt())
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, InboxQueryServiceLogConstant.RESPONSES_BUILT,
                responses.size());
        return responses;
    }
}
