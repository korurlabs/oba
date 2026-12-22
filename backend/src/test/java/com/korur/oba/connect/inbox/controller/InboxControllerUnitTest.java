package com.korur.oba.connect.inbox.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.controller.InboxControllerResponseConstant;
import com.korur.oba.connect.inbox.dto.request.InboxNotificationQueryRequest;
import com.korur.oba.connect.inbox.dto.response.InboxNotificationResponse;
import com.korur.oba.connect.inbox.dto.response.InboxUnreadCountResponse;
import com.korur.oba.connect.inbox.service.InboxQueryService;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Checks the path, the role and the answer of {@link InboxController}.
 *
 * Bigger picture:
 * Clients rely on this path, and the role decides who reaches the inbox at all. Both services are mocked,
 * so the tests check whose inbox is read or changed, not which notifications count.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
class InboxControllerUnitTest {

    @Mock
    private InboxQueryService inboxQueryService;

    @Mock
    private InboxService inboxService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private InboxController controller;

    private final UUID organizationId = UUID.randomUUID();
    private User user;

    @BeforeEach
    void setUp() {
        // The signed-in user, known by their id.
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    @Nested
    @DisplayName("Listing the notifications of the signed-in member")
    class ListNotifications {

        @Test
        @DisplayName("The list is served at /inbox/notifications to every member, a GUEST included")
        void endpoint_isServedAtTheInboxPathToGuestsAndUp() throws NoSuchMethodException {
            // Arrange: the endpoint that lists.
            Method handler = InboxController.class.getMethod("listNotifications", User.class, UUID.class,
                    InboxNotificationQueryRequest.class);

            // Act: its path and the role it asks for are read.
            RequestMapping inboxMapping = InboxController.class.getAnnotation(RequestMapping.class);
            GetMapping listMapping = handler.getAnnotation(GetMapping.class);
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert: the list adds nothing to the path of the inbox, and the lowest role is enough.
            assertThat(inboxMapping.value()).containsExactly("/inbox/notifications");
            assertThat(listMapping).isNotNull();
            assertThat(listMapping.value()).isEmpty();
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.GUEST);
        }

        @Test
        @DisplayName("The member gets a page of their own notifications in the organization of the header")
        void signedInMember_getsTheirPageInTheOrganizationOfTheHeader() {
            // Arrange: the second page of the user's notifications holds the last of 26.
            InboxNotificationQueryRequest request = new InboxNotificationQueryRequest();
            InboxNotificationResponse last = InboxNotificationResponse.builder().id(UUID.randomUUID()).build();
            when(inboxQueryService.listNotifications(organizationId, user.getId(), request))
                    .thenReturn(new PageImpl<>(List.of(last), PageRequest.of(1, 25), 26));

            // Act: the user asks for the page.
            ResponseEntity<CustomResponse<List<InboxNotificationResponse>>> response =
                    controller.listNotifications(user, organizationId, request);

            // Assert: the request succeeds and the answer holds the notification and the place of the page.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().success()).isTrue();
            assertThat(response.getBody().message())
                    .isEqualTo(InboxControllerResponseConstant.RESPONSE_NOTIFICATIONS_RETRIEVED);
            assertThat(response.getBody().data()).containsExactly(last);
            assertThat(response.getBody().pagination().currentPage()).isEqualTo(2);
            assertThat(response.getBody().pagination().totalElements()).isEqualTo(26);
        }
    }

    @Nested
    @DisplayName("Counting the unread notifications of the signed-in member")
    class CountUnread {

        @Test
        @DisplayName("The count is served at /inbox/notifications/unread-count")
        void endpoint_isServedUnderTheInboxPath() throws NoSuchMethodException {
            // Arrange: the endpoint that counts.
            Method handler = InboxController.class.getMethod("countUnread", User.class, UUID.class);

            // Act: its path is read, in the part of the inbox and the part of the count.
            RequestMapping inboxMapping = InboxController.class.getAnnotation(RequestMapping.class);
            GetMapping countMapping = handler.getAnnotation(GetMapping.class);

            // Assert: together they are the path that clients call.
            assertThat(inboxMapping.value()).containsExactly("/inbox/notifications");
            assertThat(countMapping).isNotNull();
            assertThat(countMapping.value()).containsExactly("/unread-count");
        }

        @Test
        @DisplayName("Every member of the organization may ask for the count, a GUEST included")
        void endpoint_isOpenToGuestsAndUp() throws NoSuchMethodException {
            // Arrange: the endpoint that counts.
            Method handler = InboxController.class.getMethod("countUnread", User.class, UUID.class);

            // Act: the role it asks for is read.
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert: the lowest role is enough.
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.GUEST);
        }

        @Test
        @DisplayName("The member gets the number of their own unread notifications in the organization of the header")
        void signedInMember_getsTheirCountInTheOrganizationOfTheHeader() {
            // Arrange: the user has four unread notifications in this organization.
            when(inboxQueryService.countUnread(organizationId, user.getId())).thenReturn(4);

            // Act: the user asks for the count.
            ResponseEntity<CustomResponse<InboxUnreadCountResponse>> response =
                    controller.countUnread(user, organizationId);

            // Assert: the request succeeds and the answer holds that number.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().success()).isTrue();
            assertThat(response.getBody().message())
                    .isEqualTo(InboxControllerResponseConstant.RESPONSE_UNREAD_COUNT_RETRIEVED);
            assertThat(response.getBody().data().unreadCount()).isEqualTo(4);
        }
    }

    @Nested
    @DisplayName("Marking one notification of the signed-in member as read")
    class MarkRead {

        @Test
        @DisplayName("One notification is marked as read at /inbox/notifications/{notificationId}/read")
        void endpoint_isServedUnderTheInboxPath() throws NoSuchMethodException {
            // Arrange: the endpoint that marks one notification.
            Method handler = InboxController.class.getMethod("markRead", User.class, UUID.class, UUID.class);

            // Act: its path is read, in the part of the inbox and the part of the action.
            RequestMapping inboxMapping = InboxController.class.getAnnotation(RequestMapping.class);
            PutMapping readMapping = handler.getAnnotation(PutMapping.class);

            // Assert: together they are the path that clients call.
            assertThat(inboxMapping.value()).containsExactly("/inbox/notifications");
            assertThat(readMapping).isNotNull();
            assertThat(readMapping.value()).containsExactly("/{notificationId}/read");
        }

        @Test
        @DisplayName("Every member of the organization may mark a notification as read, a GUEST included")
        void endpoint_isOpenToGuestsAndUp() throws NoSuchMethodException {
            // Arrange: the endpoint that marks one notification.
            Method handler = InboxController.class.getMethod("markRead", User.class, UUID.class, UUID.class);

            // Act: the role it asks for is read.
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert: the lowest role is enough.
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.GUEST);
        }

        @Test
        @DisplayName("The member marks their own notification as read and gets the number left to read")
        void signedInMember_getsTheirRemainingCount() {
            // Arrange: once this notification is read, the user has two left in this organization.
            UUID notificationId = UUID.randomUUID();
            when(inboxService.markRead(organizationId, user.getId(), notificationId))
                    .thenReturn(new InboxUnreadCountResponse(2));

            // Act: the user marks the notification as read.
            ResponseEntity<CustomResponse<InboxUnreadCountResponse>> response =
                    controller.markRead(user, organizationId, notificationId);

            // Assert: the request succeeds and the answer holds the number that is left.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().success()).isTrue();
            assertThat(response.getBody().message())
                    .isEqualTo(InboxControllerResponseConstant.RESPONSE_NOTIFICATION_READ);
            assertThat(response.getBody().data().unreadCount()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Marking all notifications of the signed-in member as read")
    class MarkAllRead {

        @Test
        @DisplayName("All notifications are marked as read at /inbox/notifications/read-all")
        void endpoint_isServedUnderTheInboxPath() throws NoSuchMethodException {
            // Arrange: the endpoint that marks all notifications.
            Method handler = InboxController.class.getMethod("markAllRead", User.class, UUID.class);

            // Act: its path is read, in the part of the inbox and the part of the action.
            RequestMapping inboxMapping = InboxController.class.getAnnotation(RequestMapping.class);
            PutMapping readMapping = handler.getAnnotation(PutMapping.class);

            // Assert: together they are the path that clients call.
            assertThat(inboxMapping.value()).containsExactly("/inbox/notifications");
            assertThat(readMapping).isNotNull();
            assertThat(readMapping.value()).containsExactly("/read-all");
        }

        @Test
        @DisplayName("Every member of the organization may mark all their notifications as read, a GUEST included")
        void endpoint_isOpenToGuestsAndUp() throws NoSuchMethodException {
            // Arrange: the endpoint that marks all notifications.
            Method handler = InboxController.class.getMethod("markAllRead", User.class, UUID.class);

            // Act: the role it asks for is read.
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert: the lowest role is enough.
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.GUEST);
        }

        @Test
        @DisplayName("The member marks all their own notifications as read and has none left to read")
        void signedInMember_getsTheirRemainingCount() {
            // Arrange: once everything is read, the user has nothing left in this organization.
            when(inboxService.markAllRead(organizationId, user.getId()))
                    .thenReturn(new InboxUnreadCountResponse(0));

            // Act: the user marks everything as read.
            ResponseEntity<CustomResponse<InboxUnreadCountResponse>> response =
                    controller.markAllRead(user, organizationId);

            // Assert: the request succeeds and the answer holds the number that is left.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().success()).isTrue();
            assertThat(response.getBody().message())
                    .isEqualTo(InboxControllerResponseConstant.RESPONSE_ALL_NOTIFICATIONS_READ);
            assertThat(response.getBody().data().unreadCount()).isZero();
        }
    }
}
