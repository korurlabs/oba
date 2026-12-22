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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.controller.InboxControllerResponseConstant;
import com.korur.oba.connect.inbox.dto.response.InboxUnreadCountResponse;
import com.korur.oba.connect.inbox.service.InboxQueryService;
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
 * Clients rely on this path, and the role decides who reaches the inbox at all. The query service is mocked,
 * so the tests check whose inbox is asked for, not which notifications count.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
class InboxControllerUnitTest {

    @Mock
    private InboxQueryService inboxQueryService;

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
}
