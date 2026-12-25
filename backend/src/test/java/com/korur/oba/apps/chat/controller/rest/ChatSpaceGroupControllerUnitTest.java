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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.service.ChatSpaceGroupService;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ChatSpaceGroupControllerUnitTest {

    @Mock
    private ChatSpaceGroupService chatSpaceGroupService;

    private ChatSpaceGroupController controller;

    private final UUID organizationId = UUID.randomUUID();
    private final User user = ChatMocks.user("Ada", "Lovelace");

    @BeforeEach
    void setUp() {
        controller = new ChatSpaceGroupController(chatSpaceGroupService, new LoggingService());
    }

    @Nested
    @DisplayName("createGroup: adding a section to a space")
    class CreateGroup {

        @Test
        @DisplayName("The space with its new group is answered with 201")
        void newGroup_isReturnedWith201() {
            // Arrange: the service creates the group "Projects" in a space.
            UUID spaceId = UUID.randomUUID();
            ChatSpaceGroupCreateRequest request = new ChatSpaceGroupCreateRequest("Projects");
            ChatSpaceResponse space = ChatSpaceResponse.builder().id(spaceId).name("Board").build();
            when(chatSpaceGroupService.createGroup(user, organizationId, spaceId, request)).thenReturn(space);

            // Act: the admin creates the group.
            ResponseEntity<CustomResponse<ChatSpaceResponse>> response =
                    controller.createGroup(user, organizationId, spaceId, request);

            // Assert: the space comes back with 201.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(response.getBody().data()).isEqualTo(space);
        }
    }

    @Nested
    @DisplayName("updateGroup: renaming a section")
    class UpdateGroup {

        @Test
        @DisplayName("The group's space is answered with 200")
        void renamedGroup_isReturnedWith200() {
            // Arrange: the service renames the group to "Roadmap".
            UUID groupId = UUID.randomUUID();
            ChatSpaceGroupUpdateRequest request = new ChatSpaceGroupUpdateRequest("Roadmap", 0L);
            ChatSpaceResponse space = ChatSpaceResponse.builder().id(UUID.randomUUID()).name("Board").build();
            when(chatSpaceGroupService.updateGroup(user, organizationId, groupId, request)).thenReturn(space);

            // Act: the admin renames the group.
            ResponseEntity<CustomResponse<ChatSpaceResponse>> response =
                    controller.updateGroup(user, organizationId, groupId, request);

            // Assert: the group's space comes back with 200.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isEqualTo(space);
        }
    }

    @Nested
    @DisplayName("deleteGroup: removing a section")
    class DeleteGroup {

        @Test
        @DisplayName("The deletion goes to the group service and is answered with 200")
        void deletion_isDelegatedWith200() {
            // Arrange: a group of the organization.
            UUID groupId = UUID.randomUUID();

            // Act: the admin deletes the group.
            ResponseEntity<CustomResponse<Void>> response = controller.deleteGroup(organizationId, groupId);

            // Assert: the group service deleted it and the answer is 200.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            verify(chatSpaceGroupService).deleteGroup(organizationId, groupId);
        }
    }
}
