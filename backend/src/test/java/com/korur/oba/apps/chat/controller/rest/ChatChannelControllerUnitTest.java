package com.korur.oba.apps.chat.controller.rest;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatChannelCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatChannelUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatChannelService;
import com.korur.oba.apps.chat.service.ChatMessageQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ChatChannelControllerUnitTest {

    @Mock
    private ChatChannelService chatChannelService;
    @Mock
    private ChatChannelQueryService chatChannelQueryService;
    @Mock
    private ChatMessageQueryService chatMessageQueryService;

    private ChatChannelController controller;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID channelId = UUID.randomUUID();
    private final User user = ChatMocks.user("Ada", "Lovelace");
    private final ChatChannelResponse channelResponse = new ChatChannelResponse(channelId, "release",
            "release", ChatChannelType.TEXT, ChatChannelPurpose.GENERAL, ChatChannelVisibility.PUBLIC, null, null, 0,
            null, true, 3, Instant.parse("2026-10-20T08:15:00Z"), 0L);

    @BeforeEach
    void setUp() {
        controller = new ChatChannelController(chatChannelService, chatChannelQueryService, chatMessageQueryService,
                new LoggingService());
    }

    @Nested
    @DisplayName("Listing the channels")
    class ListChannels {

        @Test
        @DisplayName("The channel list of the query service is answered with 200")
        void list_returnsTheQueryServiceListWith200() {
            // Arrange: the query service lists one channel for the user.
            when(chatChannelQueryService.listChannels(user, organizationId)).thenReturn(List.of(channelResponse));

            // Act: the user asks for the channel list.
            ResponseEntity<CustomResponse<List<ChatChannelResponse>>> response =
                    controller.listChannels(user, organizationId);

            // Assert: the answer is 200 with that channel.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).containsExactly(channelResponse);
        }

        @Test
        @DisplayName("A refusal of the service goes up to the exception handler unchanged")
        void serviceRefusal_propagatesToTheExceptionHandler() {
            // Arrange: the query service refuses with not found.
            when(chatChannelQueryService.listChannels(user, organizationId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND));

            // Act and Assert: the controller lets the refusal through.
            assertThatThrownBy(() -> controller.listChannels(user, organizationId))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Creating a channel")
    class CreateChannel {

        @Test
        @DisplayName("The created channel is answered with 201")
        void create_returns201WithTheCreatedChannel() {
            // Arrange: the service creates the requested public channel.
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("release", ChatChannelVisibility.PUBLIC,
                    ChatChannelPurpose.GENERAL, null, null, null, null);
            when(chatChannelService.createChannel(user, organizationId, request)).thenReturn(channelResponse);

            // Act: the admin creates the channel.
            ResponseEntity<CustomResponse<ChatChannelResponse>> response =
                    controller.createChannel(user, organizationId, request);

            // Assert: the answer is 201 with the new channel.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(response.getBody().data()).isEqualTo(channelResponse);
        }
    }

    @Nested
    @DisplayName("Changing a channel")
    class UpdateChannel {

        @Test
        @DisplayName("The changed channel is answered with 200")
        void update_returns200WithTheUpdatedChannel() {
            // Arrange: the service applies the requested change.
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("release", ChatChannelVisibility.PUBLIC,
                    ChatChannelPurpose.GENERAL, null, null, null, null, 0L);
            when(chatChannelService.updateChannel(user, organizationId, channelId, request)).thenReturn(channelResponse);

            // Act: the admin changes the channel.
            ResponseEntity<CustomResponse<ChatChannelResponse>> response =
                    controller.updateChannel(user, organizationId, channelId, request);

            // Assert: the answer is 200 with the changed channel.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isEqualTo(channelResponse);
        }
    }

    @Nested
    @DisplayName("Deleting a channel")
    class DeleteChannel {

        @Test
        @DisplayName("The delete is handed to the service and answered with 200")
        void delete_delegatesAndReturns200() {
            // Act: the admin deletes the channel.
            ResponseEntity<CustomResponse<Void>> response = controller.deleteChannel(user, organizationId, channelId);

            // Assert: the service deletes it and the answer is 200.
            verify(chatChannelService).deleteChannel(user, organizationId, channelId);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        }
    }
}
