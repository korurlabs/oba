package com.korur.oba.apps.kalkan.permission.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kalkan.core.exception.enums.ExceptionDomainKalkanError;
import com.korur.oba.apps.kalkan.page.constant.KalkanPageConstant;
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.service.KalkanPageQueryService;
import com.korur.oba.apps.kalkan.permission.constant.KalkanPagePermissionConstant;
import com.korur.oba.apps.kalkan.permission.constant.service.KalkanPagePermissionServiceLogConstant;
import com.korur.oba.apps.kalkan.permission.dto.response.KalkanPagePermissionResponse;
import com.korur.oba.apps.kalkan.permission.entity.KalkanPagePermission;
import com.korur.oba.apps.kalkan.permission.enums.KalkanLevel;
import com.korur.oba.apps.kalkan.permission.mapper.KalkanPagePermissionMapper;
import com.korur.oba.apps.kalkan.permission.repository.KalkanPagePermissionRepository;
import com.korur.oba.apps.kalkan.permission.service.KalkanAccessQueryService;
import com.korur.oba.apps.kalkan.permission.service.KalkanPermissionQueryService;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * The {@link KalkanPermissionQueryService} implementation.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class KalkanPermissionQueryServiceImpl implements KalkanPermissionQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KalkanPermissionQueryServiceImpl.class);

    private final KalkanPagePermissionRepository kalkanPagePermissionRepository;
    private final KalkanPageQueryService kalkanPageQueryService;
    private final KalkanAccessQueryService kalkanAccessQueryService;
    private final UserQueryService userQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final KalkanPagePermissionMapper kalkanPagePermissionMapper;
    private final LoggingService loggingService;

    @Override
    public List<KalkanPagePermissionResponse> getPermissions(User user, UUID organizationId, UUID pageId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KalkanPagePermissionServiceLogConstant.LISTING_PERMISSIONS,
                pageId, organizationId);
        return getPermissionResponses(getManagedRoot(user, organizationId, pageId));
    }

    @Override
    public KalkanPage getManagedRoot(User user, UUID organizationId, UUID pageId) {
        KalkanPage page = kalkanPageQueryService.getEntity(organizationId, pageId);
        // The level check comes first, so a hidden page answers 404 before its place in the tree is revealed.
        kalkanAccessQueryService.verifyLevel(organizationId, page, user, KalkanLevel.MANAGE);
        if (page.getParent() != null) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, KalkanPagePermissionServiceLogConstant.PERMISSION_ON_CHILD,
                    user.getId(), page.getId(), organizationId);
            throw new ValidationException(ExceptionDomainKalkanError.VAL_PERMISSION_ON_CHILD,
                    Map.of(KalkanPageConstant.FIELD_PAGE_ID, page.getId().toString()));
        }
        return page;
    }

    @Override
    public List<KalkanPagePermissionResponse> getPermissionResponses(KalkanPage root) {
        List<KalkanPagePermission> permissions = kalkanPagePermissionRepository
                .findByPage_IdOrderByCreatedAtAsc(root.getId());
        if (permissions.isEmpty()) {
            return List.of();
        }
        List<UUID> userIds = permissions.stream().map(KalkanPagePermission::getUserId).distinct().toList();
        Map<UUID, User> users = userQueryService.getUserEntitiesByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return permissions.stream()
                .map(permission -> kalkanPagePermissionMapper.toResponse(permission,
                        displayNameOf(users.get(permission.getUserId()))))
                .toList();
    }

    @Override
    public Set<UUID> findActiveGrantees(UUID organizationId, UUID rootId, Collection<UUID> candidateUserIds) {
        // Record which root of which organization the readers are looked up for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPagePermissionServiceLogConstant.GRANTEES_FINDING,
                rootId, organizationId);
        // Read the candidates with a live grant on the live root who are active members and active users.
        Set<UUID> activeGranteesOfTheRoot = findActiveGranteesOfTheRoot(organizationId, rootId, candidateUserIds);
        // Keep only the grantees who may still open Kalkan, since revoking the app leaves page grants live.
        Set<UUID> kalkanUsers = keepKalkanUsers(organizationId, activeGranteesOfTheRoot);
        // Record how many readers were found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPagePermissionServiceLogConstant.GRANTEES_FOUND,
                rootId, organizationId, kalkanUsers.size());
        return kalkanUsers;
    }

    /** The candidates with a live grant on the live root of the organization who are active members and users. */
    private Set<UUID> findActiveGranteesOfTheRoot(UUID organizationId, UUID rootId, Collection<UUID> candidateUserIds) {
        Set<UUID> activeGrantees = new LinkedHashSet<>();
        // Without a root there is no grant to read.
        if (rootId == null) {
            return activeGrantees;
        }
        // An empty IN list is not valid SQL everywhere, and there is nobody to check.
        if (candidateUserIds == null || candidateUserIds.isEmpty()) {
            return activeGrantees;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPagePermissionServiceLogConstant.GRANTEES_SELECTING,
                rootId, candidateUserIds.size());
        // The organization filter on the root and on the membership keeps another organization's grants out.
        List<UUID> granteeIds = kalkanPagePermissionRepository.findActiveGranteeIds(organizationId, rootId,
                candidateUserIds);
        for (UUID granteeId : granteeIds) {
            activeGrantees.add(granteeId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPagePermissionServiceLogConstant.GRANTEES_SELECTED,
                activeGrantees.size(), rootId);
        return activeGrantees;
    }

    /** The grantees who may open Kalkan in the organization, by the rule the request gate applies. */
    private Set<UUID> keepKalkanUsers(UUID organizationId, Set<UUID> grantees) {
        // Nobody to check means no app access query.
        if (grantees.isEmpty()) {
            return grantees;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                KalkanPagePermissionServiceLogConstant.GRANTEES_APP_FILTERING, organizationId, grantees.size());
        Set<UUID> usersWithKalkanAccess = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KALKAN,
                grantees);
        grantees.retainAll(usersWithKalkanAccess);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                KalkanPagePermissionServiceLogConstant.GRANTEES_APP_FILTERED, grantees.size(), organizationId);
        return grantees;
    }

    // The member's full name, else the email, as the other apps show members.
    private static String displayNameOf(User user) {
        if (user == null) {
            return null;
        }
        UserProfile profile = user.getProfile();
        String firstName = profile == null || profile.getFirstName() == null ? "" : profile.getFirstName().trim();
        String lastName = profile == null || profile.getLastName() == null ? "" : profile.getLastName().trim();
        String name = (firstName + KalkanPagePermissionConstant.NAME_SEPARATOR + lastName).trim();
        return name.isEmpty() ? user.getEmail() : name;
    }
}
