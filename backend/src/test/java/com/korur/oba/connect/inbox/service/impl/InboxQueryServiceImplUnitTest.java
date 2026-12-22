package com.korur.oba.connect.inbox.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.dto.request.InboxNotificationQueryRequest;
import com.korur.oba.connect.inbox.dto.response.InboxNotificationResponse;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.connect.inbox.mapper.InboxNotificationMapper;
import com.korur.oba.connect.inbox.repository.InboxNotificationRepository;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Checks whose notifications, and from which apps, {@link InboxQueryServiceImpl} counts and lists.
 *
 * Bigger picture:
 * The service joins the membership, the app access and the stored notifications. The repository is mocked, so the tests
 * check what is asked of the database, not what it answers.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
class InboxQueryServiceImplUnitTest {

    @Mock
    private InboxNotificationRepository inboxNotificationRepository;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private InboxNotificationMapper inboxNotificationMapper;

    @Mock
    private SortResolver sortResolver;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private InboxQueryServiceImpl service;

    @Captor
    private ArgumentCaptor<Specification<InboxNotification>> countedNotifications;

    @Captor
    private ArgumentCaptor<Specification<InboxNotification>> listedNotifications;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @Nested
    @DisplayName("Counting the unread notifications of a member")
    class CountUnread {

        @Test
        @DisplayName("The member gets the number of unread notifications that were found")
        void unreadNotifications_returnsTheirNumber() {
            // Arrange
            // The user is a member who can open one app.
            OrganizationMember membership = OrganizationMember.builder().build();
            when(organizationMemberQueryService.findMember(organizationId, userId))
                    .thenReturn(Optional.of(membership));
            when(appAccessQueryService.listAccessibleApps(membership)).thenReturn(List.of(App.KAZAN));
            // Three unread notifications are stored for them.
            when(inboxNotificationRepository.count(any(Specification.class))).thenReturn(3L);

            // Act: the unread notifications are counted.
            int unreadCount = service.countUnread(organizationId, userId);

            // Assert: the member gets that number.
            assertThat(unreadCount).isEqualTo(3);
        }

        @Test
        @DisplayName("Only the member's own notifications in the organization, from the member's apps, are counted")
        void member_countsOwnNotificationsOfTheAppsOfTheMembership(
                @Mock Root<InboxNotification> root, @Mock CriteriaQuery<?> query, @Mock CriteriaBuilder cb,
                @Mock Path<Object> organizationPath, @Mock Path<Object> recipientPath,
                @Mock Path<Object> appPath, @Mock Path<Object> readAtPath) {
            // Arrange
            // The membership gives access to two apps.
            OrganizationMember membership = OrganizationMember.builder().build();
            List<App> accessibleApps = List.of(App.KAZAN, App.KALKAN);
            when(organizationMemberQueryService.findMember(organizationId, userId))
                    .thenReturn(Optional.of(membership));
            when(appAccessQueryService.listAccessibleApps(membership)).thenReturn(accessibleApps);
            // Each property of a notification can be told apart in the conditions.
            when(root.get(InboxConstant.FIELD_ORGANIZATION_ID)).thenReturn(organizationPath);
            when(root.get(InboxConstant.FIELD_RECIPIENT_ID)).thenReturn(recipientPath);
            when(root.get(InboxConstant.FIELD_APP)).thenReturn(appPath);
            when(root.get(InboxConstant.FIELD_READ_AT)).thenReturn(readAtPath);

            // Act: the unread notifications are counted, and the conditions of that count are written out.
            service.countUnread(organizationId, userId);
            verify(inboxNotificationRepository).count(countedNotifications.capture());
            countedNotifications.getValue().toPredicate(root, query, cb);

            // Assert: the organization and the recipient are those of the request.
            verify(cb).equal(organizationPath, organizationId);
            verify(cb).equal(recipientPath, userId);
            // The apps are those of the membership, and only unread notifications count.
            verify(appPath).in(accessibleApps);
            verify(cb).isNull(readAtPath);
        }

        @Test
        @DisplayName("Without a membership, app access is asked for no member")
        void noMembership_asksForTheAppsOfNoMember() {
            // Arrange: the user does not belong to the organization.
            when(organizationMemberQueryService.findMember(organizationId, userId)).thenReturn(Optional.empty());

            // Act: the unread notifications are counted.
            service.countUnread(organizationId, userId);

            // Assert: the apps are asked for without a membership, which gives access to none.
            verify(appAccessQueryService).listAccessibleApps(null);
        }
    }

    @Nested
    @DisplayName("Listing the notifications of a member")
    class ListNotifications {

        private final InboxNotificationQueryRequest request = new InboxNotificationQueryRequest();

        @Test
        @DisplayName("The member gets the notifications of the page, with its position and the total that matched")
        void secondPage_keepsPositionAndTotal() {
            // Arrange
            // The second page of two is asked for.
            request.setPage(2);
            request.setAmount(2);
            Pageable secondPage = request.toPageable();
            when(sortResolver.toPageable(request)).thenReturn(secondPage);
            // Five notifications match, and two of them are on that page.
            List<InboxNotification> stored = List.of(new InboxNotification(), new InboxNotification());
            when(inboxNotificationRepository.findAll(any(Specification.class), eq(secondPage)))
                    .thenReturn(new PageImpl<>(stored, secondPage, 5));
            // Each of them has its own response.
            List<InboxNotificationResponse> responses = List.of(
                    InboxNotificationResponse.builder().id(UUID.randomUUID()).build(),
                    InboxNotificationResponse.builder().id(UUID.randomUUID()).build());
            when(inboxNotificationMapper.toListResponses(stored)).thenReturn(responses);

            // Act: the page is listed.
            Page<InboxNotificationResponse> page = service.listNotifications(organizationId, userId, request);

            // Assert: the responses keep their order, and the position and the total are those of the page read.
            assertThat(page.getContent()).isEqualTo(responses);
            assertThat(page.getPageable()).isEqualTo(secondPage);
            assertThat(page.getTotalElements()).isEqualTo(5);
        }

        @Test
        @DisplayName("Only the member's own notifications in the organization, from the member's apps, are listed")
        void member_listsOwnNotificationsOfTheAppsOfTheMembership(
                @Mock Root<InboxNotification> root, @Mock CriteriaQuery<?> query, @Mock CriteriaBuilder cb,
                @Mock Path<Object> organizationPath, @Mock Path<Object> recipientPath,
                @Mock Path<Object> appPath, @Mock Path<Object> readAtPath) {
            // Arrange
            // The membership gives access to two apps.
            OrganizationMember membership = OrganizationMember.builder().build();
            List<App> accessibleApps = List.of(App.KAZAN, App.KALKAN);
            when(organizationMemberQueryService.findMember(organizationId, userId))
                    .thenReturn(Optional.of(membership));
            when(appAccessQueryService.listAccessibleApps(membership)).thenReturn(accessibleApps);
            // The unread notifications of one app are asked for, and none is stored.
            request.setUnread(true);
            request.setApp(App.KAZAN);
            noNotificationIsStored();
            // Each property of a notification can be told apart in the conditions.
            when(root.get(InboxConstant.FIELD_ORGANIZATION_ID)).thenReturn(organizationPath);
            when(root.get(InboxConstant.FIELD_RECIPIENT_ID)).thenReturn(recipientPath);
            when(root.get(InboxConstant.FIELD_APP)).thenReturn(appPath);
            when(root.get(InboxConstant.FIELD_READ_AT)).thenReturn(readAtPath);

            // Act: the notifications are listed, and the conditions of that list are written out.
            service.listNotifications(organizationId, userId, request);
            verify(inboxNotificationRepository).findAll(listedNotifications.capture(), any(Pageable.class));
            listedNotifications.getValue().toPredicate(root, query, cb);

            // Assert: the organization and the recipient are those of the request.
            verify(cb).equal(organizationPath, organizationId);
            verify(cb).equal(recipientPath, userId);
            // The apps are those of the membership, and both filters of the request are applied.
            verify(appPath).in(accessibleApps);
            verify(cb).equal(appPath, App.KAZAN);
            verify(cb).isNull(readAtPath);
        }

        @Test
        @DisplayName("Without a membership, app access is asked for no member")
        void noMembership_asksForTheAppsOfNoMember() {
            // Arrange: the user does not belong to the organization, and no notification is found.
            when(organizationMemberQueryService.findMember(organizationId, userId)).thenReturn(Optional.empty());
            noNotificationIsStored();

            // Act: the notifications are listed.
            service.listNotifications(organizationId, userId, request);

            // Assert: the apps are asked for without a membership, which gives access to none.
            verify(appAccessQueryService).listAccessibleApps(null);
        }

        private void noNotificationIsStored() {
            Pageable firstPage = request.toPageable();
            when(sortResolver.toPageable(request)).thenReturn(firstPage);
            when(inboxNotificationRepository.findAll(any(Specification.class), eq(firstPage)))
                    .thenReturn(new PageImpl<>(List.of(), firstPage, 0));
        }
    }
}
