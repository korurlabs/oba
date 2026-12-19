package com.korur.oba.apps.kazan.chat.controller.rest;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceChannelStateResponse;
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceTokenResponse;
import com.korur.oba.apps.kazan.chat.mock_data.ChatMocks;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceQueryService;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceService;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ChatVoiceControllerUnitTest {

    @Mock
    private ChatVoiceService chatVoiceService;
    @Mock
    private ChatVoiceQueryService chatVoiceQueryService;

    @Nested
    @DisplayName("Joining a voice channel")
    class IssueToken {

        @Test
        @DisplayName("The service's token is answered with 200")
        void token_isAnsweredWith200() {
            // Arrange: the service issues a token.
            ChatVoiceController controller = new ChatVoiceController(chatVoiceService, chatVoiceQueryService,
                    new LoggingService());
            UUID organizationId = UUID.randomUUID();
            UUID channelId = UUID.randomUUID();
            User user = ChatMocks.user("Ada", "Lovelace");
            ChatVoiceTokenResponse token = new ChatVoiceTokenResponse("wss://livekit.example.test",
                    "kazan-voice-" + channelId, "token", Instant.parse("2026-12-19T10:10:00Z"));
            when(chatVoiceService.issueToken(user, organizationId, channelId)).thenReturn(token);

            // Act: ask for it.
            ResponseEntity<CustomResponse<ChatVoiceTokenResponse>> response =
                    controller.issueToken(user, organizationId, channelId);

            // Assert: 200 with the token.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isEqualTo(token);
        }
    }

    @Nested
    @DisplayName("Listing who is in each voice channel")
    class ListParticipants {

        @Test
        @DisplayName("The service's channel states are answered with 200")
        void states_areAnsweredWith200() {
            // Arrange: the service lists one occupied channel.
            ChatVoiceController controller = new ChatVoiceController(chatVoiceService, chatVoiceQueryService,
                    new LoggingService());
            UUID organizationId = UUID.randomUUID();
            User user = ChatMocks.user("Ada", "Lovelace");
            List<ChatVoiceChannelStateResponse> states = List.of(ChatVoiceChannelStateResponse.builder()
                    .channelId(UUID.randomUUID())
                    .participants(List.of())
                    .build());
            when(chatVoiceQueryService.listParticipants(user, organizationId)).thenReturn(states);

            // Act: ask for them.
            ResponseEntity<CustomResponse<List<ChatVoiceChannelStateResponse>>> response =
                    controller.listParticipants(user, organizationId);

            // Assert: 200 with the states.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isEqualTo(states);
        }
    }
}
