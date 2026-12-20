package com.korur.oba.apps.kaya.identity.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.identity.constant.IdentityConstant;
import com.korur.oba.apps.kaya.identity.constant.service.UserServiceLogConstant;
import com.korur.oba.apps.kaya.identity.helper.UserDisplayNameHelper;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.dojo.exception.enums.ExceptionNotFoundError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class KayaUserQueryServiceImpl implements KayaUserQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KayaUserQueryServiceImpl.class);

    private final UserQueryService userQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final LoggingService loggingService;

    @Override
    public User getEntityByKeycloakId(String keycloakId) {
        return userQueryService.findUserByKeycloakId(keycloakId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, UserServiceLogConstant.USER_NOT_FOUND, keycloakId);
                    return new NotFoundException(ExceptionNotFoundError.RESOURCE_FOUND,
                            Map.of(IdentityConstant.FIELD_KEYCLOAK_ID, keycloakId));
                });
    }

    @Override
    public Optional<User> findEntityByKeycloakId(String keycloakId) {
        return userQueryService.findUserByKeycloakId(keycloakId);
    }

    @Override
    public User getEntityById(UUID userId) {
        return userQueryService.getUserEntityById(userId);
    }

    @Override
    public User requireMemberUser(UUID organizationId, UUID userId) {
        ensureMember(organizationId, userId);
        return userQueryService.getUserEntityById(userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public User getMemberEntityForUpdate(UUID organizationId, UUID userId) {
        ensureMember(organizationId, userId);
        return userQueryService.getUserEntityForUpdate(userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockUserForKeyShare(UUID userId) {
        userQueryService.lockUserForKeyShare(userId);
    }

    @Override
    public Map<UUID, String> getDisplayNames(UUID organizationId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userQueryService.getUserEntitiesByIds(new ArrayList<>(userIds)).stream()
                .collect(Collectors.toMap(User::getId, UserDisplayNameHelper::displayNameOf));
    }

    @Override
    public Map<UUID, String> getDisplayNamesIncludingDeleted(UUID organizationId, Collection<UUID> userIds) {
        // Only the organization's members, removed ones included, and its agents are read, past the soft
        // delete, so a person who left is still found and another organization's people are not.
        List<User> users = userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, userIds);

        // Every user found keeps a name, a deleted one too; an unknown id has no user and no entry.
        return buildDisplayNames(users);
    }

    @Override
    public Map<UUID, User> getHumanEntitiesByIds(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userQueryService.getUserEntitiesByIds(new ArrayList<>(userIds)).stream()
                .filter(user -> user.getKind() == UserKind.HUMAN)
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    @Override
    public Map<UUID, UserKind> getKinds(UUID organizationId, Collection<UUID> userIds) {
        // Read the organization's members and agents once for the whole page, deleted ones included, and note per user
        // whether it is a person or an agent; a user outside the organization is not described.
        return findKindPerUser(organizationId, userIds);
    }

    @Override
    public Map<UUID, OrganizationMemberStatus> getMemberStatuses(UUID organizationId, Collection<UUID> userIds) {
        // Only this organization's memberships are read, so no other organization of the user shows through.
        return organizationMemberQueryService.findStatusesByUserIds(organizationId, userIds);
    }

    /**
     * The kind of each member or agent of the organization among the ids, deleted users included, read in one query;
     * an empty list asks nothing.
     */
    private Map<UUID, UserKind> findKindPerUser(UUID organizationId, Collection<UUID> userIds) {
        Map<UUID, UserKind> kindPerUser = new HashMap<>();
        // Without users there is nothing to look up, so the database is not asked.
        if (userIds.isEmpty()) {
            return kindPerUser;
        }
        // Note the kind of every member or agent of the organization found, a deleted one too, so history keeps
        // marking a person or an agent that left; an unknown id, or a user of another organization, has no entry.
        for (User user : userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, userIds)) {
            kindPerUser.put(user.getId(), user.getKind());
        }
        return kindPerUser;
    }

    private Map<UUID, String> buildDisplayNames(List<User> users) {
        Map<UUID, String> displayNames = new HashMap<>();
        for (User user : users) {
            displayNames.put(user.getId(), UserDisplayNameHelper.displayNameOf(user));
        }
        return displayNames;
    }

    private void ensureMember(UUID organizationId, UUID userId) {
        // A user of another organization answers the same 404 as an unknown id, so ids cannot be
        // probed across tenants.
        if (organizationMemberQueryService.findMember(organizationId, userId).isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, UserServiceLogConstant.MEMBER_USER_NOT_FOUND, userId, organizationId);
            throw new NotFoundException(ExceptionDomainKayaError.NOT_RESOURCE_FOUND,
                    Map.of(IdentityConstant.FIELD_USER_ID, userId.toString()));
        }
    }
}
