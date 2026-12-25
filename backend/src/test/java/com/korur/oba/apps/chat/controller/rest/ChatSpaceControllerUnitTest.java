package com.korur.oba.apps.chat.controller.rest;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceLayoutRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrderRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrganizationGroupsRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceLayoutResponse;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ChatSpaceControllerUnitTest {

    @Mock
    private ChatSpaceQueryService chatSpaceQueryService;
    @Mock
    private ChatSpaceService chatSpaceService;

    private ChatSpaceController controller;

    private final UUID organizationId = UUID.randomUUID();
    private final User user = ChatMocks.user("Ada", "Lovelace");

    @BeforeEach
    void setUp() {
        controller = new ChatSpaceController(chatSpaceQueryService, chatSpaceService, new LoggingService());
    }

    @Nested
    @DisplayName("listSpaces: listing the caller's spaces")
    class ListSpaces {

        @Test
        @DisplayName("The query service's spaces are answered with 200")
        void spaces_areReturnedWith200() {
            // Arrange: the query service lists one space for the caller.
            ChatSpaceResponse space = ChatSpaceResponse.builder().id(UUID.randomUUID()).name("Board").build();
            when(chatSpaceQueryService.listSpaces(user, organizationId)).thenReturn(List.of(space));

            // Act: the caller lists the spaces.
            ResponseEntity<CustomResponse<List<ChatSpaceResponse>>> response =
                    controller.listSpaces(user, organizationId);

            // Assert: the answer is 200 with that space.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).containsExactly(space);
        }
    }

    @Nested
    @DisplayName("createSpace: creating a space")
    class CreateSpace {

        @Test
        @DisplayName("The new space is answered with 201")
        void newSpace_isReturnedWith201() {
            // Arrange: the service creates the space Board.
            ChatSpaceCreateRequest request = new ChatSpaceCreateRequest("Board", List.of(), null);
            ChatSpaceResponse space = ChatSpaceResponse.builder().id(UUID.randomUUID()).name("Board").build();
            when(chatSpaceService.createSpace(user, organizationId, request)).thenReturn(space);

            // Act: the controller handles the create.
            ResponseEntity<CustomResponse<ChatSpaceResponse>> response =
                    controller.createSpace(user, organizationId, request);

            // Assert: the space is answered with 201.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(response.getBody().data()).isSameAs(space);
        }
    }

    @Nested
    @DisplayName("updateSpace: renaming a space")
    class UpdateSpace {

        @Test
        @DisplayName("The renamed space is answered with 200")
        void renamedSpace_isReturnedWith200() {
            // Arrange: the service renames the space to Design.
            UUID spaceId = UUID.randomUUID();
            ChatSpaceUpdateRequest request = new ChatSpaceUpdateRequest("Design", 0L);
            ChatSpaceResponse space = ChatSpaceResponse.builder().id(spaceId).name("Design").build();
            when(chatSpaceService.updateSpace(user, organizationId, spaceId, request)).thenReturn(space);

            // Act: the controller handles the rename.
            ResponseEntity<CustomResponse<ChatSpaceResponse>> response =
                    controller.updateSpace(user, organizationId, spaceId, request);

            // Assert: the renamed space is answered with 200.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isSameAs(space);
        }
    }

    @Nested
    @DisplayName("deleteSpace: deleting a space")
    class DeleteSpace {

        @Test
        @DisplayName("The service deletes the space")
        void space_isDeletedByTheService() {
            // Arrange: a space to delete.
            UUID spaceId = UUID.randomUUID();

            // Act: the controller handles the delete.
            controller.deleteSpace(organizationId, spaceId);

            // Assert: the service deletes the space of the organization.
            verify(chatSpaceService).deleteSpace(organizationId, spaceId);
        }

        @Test
        @DisplayName("A deleted space is answered with 200")
        void space_isAnsweredWith200() {
            // Arrange: a space to delete.
            UUID spaceId = UUID.randomUUID();

            // Act: the controller handles the delete.
            ResponseEntity<CustomResponse<Void>> response = controller.deleteSpace(organizationId, spaceId);

            // Assert: 200 is answered.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        }
    }

    @Nested
    @DisplayName("addMembers: naming users on a space")
    class AddMembers {

        @Test
        @DisplayName("The space is answered with 200 after its members are added")
        void addedMembers_returnSpaceWith200() {
            // Arrange: the service names one user on the space and answers the space.
            UUID spaceId = UUID.randomUUID();
            ChatChannelMembersRequest request = new ChatChannelMembersRequest(List.of(UUID.randomUUID()));
            ChatSpaceResponse space = ChatSpaceResponse.builder().id(spaceId).name("Board").build();
            when(chatSpaceService.addMembers(user, organizationId, spaceId, request)).thenReturn(space);

            // Act: the admin calls the endpoint.
            ResponseEntity<CustomResponse<ChatSpaceResponse>> response =
                    controller.addMembers(user, organizationId, spaceId, request);

            // Assert: 200 with the space.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isSameAs(space);
        }
    }

    @Nested
    @DisplayName("removeMember: taking a user off a space's list")
    class RemoveMember {

        @Test
        @DisplayName("The user is taken off and 200 is answered")
        void member_isRemovedWith200() {
            // Arrange: a space and the user to take off it.
            UUID spaceId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            // Act: the caller calls the endpoint.
            ResponseEntity<CustomResponse<Void>> response =
                    controller.removeMember(user, organizationId, spaceId, userId);

            // Assert: 200, and the service took the user off.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            verify(chatSpaceService).removeMember(user, organizationId, spaceId, userId);
        }
    }

    @Nested
    @DisplayName("addOrganizationGroups: assigning organization groups to a space")
    class AddOrganizationGroups {

        @Test
        @DisplayName("The space is answered with 200 after its groups are assigned")
        void assignedGroups_returnSpaceWith200() {
            // Arrange: the service assigns one group and answers the space.
            UUID spaceId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request =
                    new ChatSpaceOrganizationGroupsRequest(List.of(UUID.randomUUID()));
            ChatSpaceResponse space = ChatSpaceResponse.builder().id(spaceId).name("Board").build();
            when(chatSpaceService.addOrganizationGroups(user, organizationId, spaceId, request)).thenReturn(space);

            // Act: the admin assigns the group.
            ResponseEntity<CustomResponse<ChatSpaceResponse>> response =
                    controller.addOrganizationGroups(user, organizationId, spaceId, request);

            // Assert: 200 with the space the service answered.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isSameAs(space);
        }
    }

    @Nested
    @DisplayName("removeOrganizationGroup: taking an organization group off a space")
    class RemoveOrganizationGroup {

        @Test
        @DisplayName("The group is taken off and 200 is answered")
        void group_isRemovedWith200() {
            // Arrange: a space and the group to take off it.
            UUID spaceId = UUID.randomUUID();
            UUID groupId = UUID.randomUUID();

            // Act: the admin takes the group off.
            ResponseEntity<CustomResponse<Void>> response =
                    controller.removeOrganizationGroup(organizationId, spaceId, groupId);

            // Assert: 200, and the service took that group off that space.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            verify(chatSpaceService).removeOrganizationGroup(organizationId, spaceId, groupId);
        }
    }

    @Nested
    @DisplayName("orderSpaces: setting the organization's space order")
    class OrderSpaces {

        @Test
        @DisplayName("The spaces in their new order are answered with 200")
        void orderedSpaces_areReturnedWith200() {
            // Arrange: the service answers the space list in its new order.
            UUID spaceId = UUID.randomUUID();
            ChatSpaceOrderRequest request = new ChatSpaceOrderRequest(List.of(new ChatSpaceOrderRequest.Space(spaceId, 0L)));
            List<ChatSpaceResponse> spaces = List.of(ChatSpaceResponse.builder().id(spaceId).name("Team").build());
            when(chatSpaceService.orderSpaces(user, organizationId, request)).thenReturn(spaces);

            // Act: the admin saves the order.
            ResponseEntity<CustomResponse<List<ChatSpaceResponse>>> response =
                    controller.orderSpaces(user, organizationId, request);

            // Assert: the caller gets 200 with the spaces the service answered.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isSameAs(spaces);
        }
    }

    @Nested
    @DisplayName("updateLayout: setting a space's channel layout")
    class UpdateLayout {

        @Test
        @DisplayName("The arranged space is answered with 200")
        void arrangedSpace_isReturnedWith200() {
            // Arrange: the service answers the arranged space with its channel versions.
            UUID spaceId = UUID.randomUUID();
            ChatSpaceLayoutRequest request = new ChatSpaceLayoutRequest(
                    List.of(new ChatSpaceLayoutRequest.Channel(UUID.randomUUID(), 0L)), List.of());
            ChatSpaceLayoutResponse space = ChatSpaceLayoutResponse.builder()
                    .space(ChatSpaceResponse.builder().id(spaceId).name("Team").build())
                    .channels(List.of())
                    .build();
            when(chatSpaceService.updateLayout(user, organizationId, spaceId, request)).thenReturn(space);

            // Act: the admin saves the layout.
            ResponseEntity<CustomResponse<ChatSpaceLayoutResponse>> response =
                    controller.updateLayout(user, organizationId, spaceId, request);

            // Assert: the caller gets 200 with the space the service answered.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isSameAs(space);
        }
    }
}
