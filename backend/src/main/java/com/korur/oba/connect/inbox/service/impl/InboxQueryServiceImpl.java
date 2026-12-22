package com.korur.oba.connect.inbox.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.service.InboxQueryServiceLogConstant;
import com.korur.oba.connect.inbox.repository.InboxNotificationRepository;
import com.korur.oba.connect.inbox.service.InboxQueryService;
import com.korur.oba.connect.inbox.specification.InboxNotificationSpecification;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Implements {@link InboxQueryService}.
 *
 * Bigger picture:
 * App access is read again for every request, so the notifications of an app the member has lost are left
 * out at once and come back when the access returns.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InboxQueryServiceImpl implements InboxQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(InboxQueryServiceImpl.class);

    private final InboxNotificationRepository inboxNotificationRepository;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final LoggingService loggingService;

    @Override
    public int countUnread(UUID organizationId, UUID userId) {
        // Record the start; the log line already says who asks and in which organization.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, InboxQueryServiceLogConstant.UNREAD_COUNTING);
        // The membership decides which apps the user can open in this organization.
        Optional<OrganizationMember> membership = organizationMemberQueryService.findMember(organizationId, userId);
        // Without a membership no app is accessible, so nothing is counted.
        List<App> accessibleApps = appAccessQueryService.listAccessibleApps(membership.orElse(null));
        // Count the user's own unread notifications that come from those apps.
        int unreadCount = Math.toIntExact(inboxNotificationRepository.count(
                InboxNotificationSpecification.unreadVisibleTo(organizationId, userId, accessibleApps)));
        // Record how many there are, to explain a number that looks wrong.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, InboxQueryServiceLogConstant.UNREAD_COUNTED,
                unreadCount);
        return unreadCount;
    }
}
