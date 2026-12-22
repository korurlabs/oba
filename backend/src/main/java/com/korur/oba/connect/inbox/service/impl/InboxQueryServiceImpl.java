package com.korur.oba.connect.inbox.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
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
import com.korur.oba.connect.inbox.dto.request.InboxNotificationQueryRequest;
import com.korur.oba.connect.inbox.dto.response.InboxNotificationResponse;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.connect.inbox.mapper.InboxNotificationMapper;
import com.korur.oba.connect.inbox.repository.InboxNotificationRepository;
import com.korur.oba.connect.inbox.service.InboxQueryService;
import com.korur.oba.connect.inbox.specification.InboxNotificationSpecification;
import com.korur.oba.dojo.dto.SortResolver;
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
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InboxQueryServiceImpl implements InboxQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(InboxQueryServiceImpl.class);

    private final InboxNotificationRepository inboxNotificationRepository;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final InboxNotificationMapper inboxNotificationMapper;
    private final SortResolver sortResolver;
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

    @Override
    public Page<InboxNotificationResponse> listNotifications(UUID organizationId, UUID userId,
            InboxNotificationQueryRequest request) {
        // Record which page is asked for; the log line already says who asks and in which organization.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, InboxQueryServiceLogConstant.NOTIFICATIONS_LISTING,
                request.getPage(), request.getAmount());
        // The membership decides which apps the user can open in this organization.
        Optional<OrganizationMember> membership = organizationMemberQueryService.findMember(organizationId, userId);
        // Without a membership no app is accessible, so the page is empty.
        List<App> accessibleApps = appAccessQueryService.listAccessibleApps(membership.orElse(null));
        // Read one page of the user's own notifications from those apps that match the filters, newest first.
        Page<InboxNotification> pageOfNotifications = inboxNotificationRepository.findAll(
                InboxNotificationSpecification.filterBy(organizationId, userId, accessibleApps, request),
                sortResolver.toPageable(request));
        // Put together what the user sees for each notification, with the names of the page read at once.
        List<InboxNotificationResponse> notificationRows =
                inboxNotificationMapper.toListResponses(pageOfNotifications.getContent());
        // Keep the page position and the total that matched, so the inbox can offer the other pages.
        Page<InboxNotificationResponse> notificationPage = new PageImpl<>(notificationRows,
                pageOfNotifications.getPageable(), pageOfNotifications.getTotalElements());
        // Record how many notifications the page holds and how many matched.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, InboxQueryServiceLogConstant.NOTIFICATIONS_LISTED,
                notificationRows.size(), notificationPage.getTotalElements());
        return notificationPage;
    }
}
