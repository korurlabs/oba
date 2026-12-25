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
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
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
            ChatSpaceCreateRequest request = new ChatSpaceCreateRequest("Board", List.of());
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
}
