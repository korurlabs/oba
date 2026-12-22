package com.korur.oba.shrine.mention.controller;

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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.constant.controller.MentionControllerResponseConstant;
import com.korur.oba.shrine.mention.dto.request.MentionKeyRequest;
import com.korur.oba.shrine.mention.dto.request.MentionResolveRequest;
import com.korur.oba.shrine.mention.dto.request.MentionTargetQueryRequest;
import com.korur.oba.shrine.mention.dto.request.MentionedInQueryRequest;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.dto.response.MentionTargetResponse;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.service.MentionQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Checks the paths, the role and the answers of {@link MentionController}.
 *
 * Bigger picture:
 * Clients rely on these paths, and the role decides who may ask at all. {@link MentionQueryService} is mocked, so
 * the tests check for whom and in which organization it is asked, not which objects the caller may read.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
class MentionControllerUnitTest {

    @Mock
    private MentionQueryService mentionQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private MentionController controller;

    private final UUID organizationId = UUID.randomUUID();
    private User user;

    @BeforeEach
    void setUp() {
        // The signed-in user, known by their id.
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    /** A member as a mention shows them: a name, no app and no page of their own. */
    private MentionTargetResponse aMentionedMember(UUID memberId) {
        return MentionTargetResponse.builder()
                .type(MentionEntityType.USER)
                .id(memberId)
                .label("Ada Lovelace")
                .path("")
                .build();
    }

    @Nested
    @DisplayName("Listing where an object is mentioned")
    class ListMentionedIn {

        @Test
        @DisplayName("The list is read with GET at /mentions/mentioned-in")
        void endpoint_isServedUnderTheMentionsPath() throws NoSuchMethodException {
            // Arrange: the endpoint that lists the mentioning objects.
            Method handler = MentionController.class.getMethod("listMentionedIn", User.class, UUID.class,
                    MentionedInQueryRequest.class);

            // Act: its path is read, in the part of the mentions and the part of the list.
            RequestMapping mentionsMapping = MentionController.class.getAnnotation(RequestMapping.class);
            GetMapping mentionedInMapping = handler.getAnnotation(GetMapping.class);

            // Assert: together they are the path that clients call.
            assertThat(mentionsMapping.value()).containsExactly("/mentions");
            assertThat(mentionedInMapping).isNotNull();
            assertThat(mentionedInMapping.value()).containsExactly("/mentioned-in");
        }

        @Test
        @DisplayName("Every member of the organization may ask where an object is mentioned, a GUEST included")
        void endpoint_isOpenToGuestsAndUp() throws NoSuchMethodException {
            // Arrange: the endpoint that lists the mentioning objects.
            Method handler = MentionController.class.getMethod("listMentionedIn", User.class, UUID.class,
                    MentionedInQueryRequest.class);

            // Act: the role it asks for is read.
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert: the lowest role is enough.
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.GUEST);
        }

        @Test
        @DisplayName("The member gets the mentioning objects found for them in the organization of the header")
        void signedInMember_getsTheMentioningObjectsInTheOrganizationOfTheHeader() {
            // Arrange
            // The user asks where one page is mentioned.
            MentionedInQueryRequest request = new MentionedInQueryRequest();
            request.setType(MentionEntityType.KALKAN_PAGE);
            request.setId(UUID.randomUUID());
            // In this organization, one object that the user may read mentions the page.
            List<MentionSourceResponse> mentioningObjects = List.of(MentionSourceResponse.builder()
                    .source(aMentionedMember(UUID.randomUUID()))
                    .mentionedAt(Instant.parse("2026-12-20T09:00:00Z"))
                    .build());
            when(mentionQueryService.listMentionedIn(eq(organizationId), same(user), same(request)))
                    .thenReturn(mentioningObjects);

            // Act: the user asks for the list.
            ResponseEntity<CustomResponse<List<MentionSourceResponse>>> response =
                    controller.listMentionedIn(user, organizationId, request);

            // Assert: the request succeeds and the answer holds that list, unchanged.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().success()).isTrue();
            assertThat(response.getBody().message())
                    .isEqualTo(MentionControllerResponseConstant.RESPONSE_MENTIONED_IN_RETRIEVED);
            assertThat(response.getBody().data()).isSameAs(mentioningObjects);
        }
    }

    @Nested
    @DisplayName("Searching items to mention")
    class ListMentionTargets {

        @Test
        @DisplayName("Items to mention are searched with GET at /mentions/targets")
        void endpoint_isServedUnderTheMentionsPath() throws NoSuchMethodException {
            // Arrange: the endpoint that searches items to mention.
            Method handler = MentionController.class.getMethod("listMentionTargets", User.class, UUID.class,
                    MentionTargetQueryRequest.class);

            // Act: its path is read, in the part of the mentions and the part of the search.
            RequestMapping mentionsMapping = MentionController.class.getAnnotation(RequestMapping.class);
            GetMapping targetsMapping = handler.getAnnotation(GetMapping.class);

            // Assert: together they are the path that clients call.
            assertThat(mentionsMapping.value()).containsExactly("/mentions");
            assertThat(targetsMapping).isNotNull();
            assertThat(targetsMapping.value()).containsExactly("/targets");
        }

        @Test
        @DisplayName("Every member of the organization may search items to mention, a GUEST included")
        void endpoint_isOpenToGuestsAndUp() throws NoSuchMethodException {
            // Arrange: the endpoint that searches items to mention.
            Method handler = MentionController.class.getMethod("listMentionTargets", User.class, UUID.class,
                    MentionTargetQueryRequest.class);

            // Act: the role it asks for is read.
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert: the lowest role is enough.
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.GUEST);
        }

        @Test
        @DisplayName("The member gets the items found for them in the organization of the header")
        void signedInMember_getsTheFoundItemsInTheOrganizationOfTheHeader() {
            // Arrange
            // The user searches for part of a name.
            MentionTargetQueryRequest request = new MentionTargetQueryRequest();
            request.setSearch("Ada");
            // In this organization, one member that the user may read matches the text.
            List<MentionTargetResponse> foundItems = List.of(aMentionedMember(UUID.randomUUID()));
            when(mentionQueryService.listMentionTargets(eq(organizationId), same(user), same(request)))
                    .thenReturn(foundItems);

            // Act: the user searches.
            ResponseEntity<CustomResponse<List<MentionTargetResponse>>> response =
                    controller.listMentionTargets(user, organizationId, request);

            // Assert: the request succeeds and the answer holds the found items, unchanged.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().success()).isTrue();
            assertThat(response.getBody().message())
                    .isEqualTo(MentionControllerResponseConstant.RESPONSE_MENTION_TARGETS_RETRIEVED);
            assertThat(response.getBody().data()).isSameAs(foundItems);
        }
    }

    @Nested
    @DisplayName("Turning mentioned items into their current label and link")
    class ResolveMentions {

        @Test
        @DisplayName("Mentioned items are resolved with POST at /mentions/resolve")
        void endpoint_isServedUnderTheMentionsPath() throws NoSuchMethodException {
            // Arrange: the endpoint that resolves mentioned items.
            Method handler = MentionController.class.getMethod("resolveMentions", User.class, UUID.class,
                    MentionResolveRequest.class);

            // Act: its path is read, in the part of the mentions and the part of the action.
            RequestMapping mentionsMapping = MentionController.class.getAnnotation(RequestMapping.class);
            PostMapping resolveMapping = handler.getAnnotation(PostMapping.class);

            // Assert: together they are the path that clients call.
            assertThat(mentionsMapping.value()).containsExactly("/mentions");
            assertThat(resolveMapping).isNotNull();
            assertThat(resolveMapping.value()).containsExactly("/resolve");
        }

        @Test
        @DisplayName("Every member of the organization may resolve mentioned items, a GUEST included")
        void endpoint_isOpenToGuestsAndUp() throws NoSuchMethodException {
            // Arrange: the endpoint that resolves mentioned items.
            Method handler = MentionController.class.getMethod("resolveMentions", User.class, UUID.class,
                    MentionResolveRequest.class);

            // Act: the role it asks for is read.
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert: the lowest role is enough.
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.GUEST);
        }

        @Test
        @DisplayName("The member gets the items resolved for them in the organization of the header")
        void signedInMember_getsTheResolvedItemsInTheOrganizationOfTheHeader() {
            // Arrange
            // The user asks for the label and link of one mentioned member.
            UUID memberId = UUID.randomUUID();
            MentionResolveRequest request = new MentionResolveRequest(
                    List.of(new MentionKeyRequest(MentionEntityType.USER, memberId)));
            // In this organization, the user may read that member.
            List<MentionTargetResponse> resolvedItems = List.of(aMentionedMember(memberId));
            when(mentionQueryService.resolveMentions(eq(organizationId), same(user), same(request)))
                    .thenReturn(resolvedItems);

            // Act: the user asks for the item.
            ResponseEntity<CustomResponse<List<MentionTargetResponse>>> response =
                    controller.resolveMentions(user, organizationId, request);

            // Assert: the request succeeds and the answer holds the resolved items, unchanged.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().success()).isTrue();
            assertThat(response.getBody().message())
                    .isEqualTo(MentionControllerResponseConstant.RESPONSE_MENTIONS_RESOLVED);
            assertThat(response.getBody().data()).isSameAs(resolvedItems);
        }
    }
}
