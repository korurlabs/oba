package com.korur.oba.apps.kazan.chat.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.event.ChatVoiceChangedEvent;
import com.korur.oba.connect.livekit.client.LiveKitRoomClient;
import com.korur.oba.connect.livekit.exception.ExceptionDomainLiveKitError;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class ChatVoiceRoomListenerUnitTest {

    @Mock
    private LiveKitRoomClient liveKitRoomClient;

    private final LiveKitProperties properties = new LiveKitProperties();
    private final UUID channelId = UUID.randomUUID();
    private ChatVoiceRoomListener listener;

    @BeforeEach
    void setUp() {
        properties.setPublicUrl("wss://livekit.example.test");
        properties.setInternalUrl("http://livekit-service:7880");
        properties.setApiKey("kazan-test");
        properties.setApiSecret("a-livekit-api-secret-of-at-least-32-bytes");
        listener = new ChatVoiceRoomListener(liveKitRoomClient, properties, new LoggingService());
    }

    @Nested
    @DisplayName("Carrying an end of access over to LiveKit")
    class OnVoiceChanged {

        @Test
        @DisplayName("The room of a deleted channel is closed")
        void roomClosed_deletesTheRoom() {
            // Act
            listener.onVoiceChanged(new ChatVoiceChangedEvent(channelId, List.of(), true));

            // Assert
            verify(liveKitRoomClient).deleteRoom("kazan-voice-" + channelId);
        }

        @Test
        @DisplayName("Each user who lost access is disconnected from the room")
        void lostReaders_areDisconnected() {
            // Arrange
            UUID userId = UUID.randomUUID();

            // Act
            listener.onVoiceChanged(new ChatVoiceChangedEvent(channelId, List.of(userId), false));

            // Assert
            verify(liveKitRoomClient).removeParticipant("kazan-voice-" + channelId, userId.toString());
        }

        @Test
        @DisplayName("A failing LiveKit is logged and does not reach the committed request")
        void failingLiveKit_staysInTheListener() {
            // Arrange
            doThrow(new BadGatewayException(ExceptionDomainLiveKitError.UPS_LIVEKIT_UNAVAILABLE))
                    .when(liveKitRoomClient).deleteRoom("kazan-voice-" + channelId);

            // Act and Assert
            assertThatCode(() -> listener.onVoiceChanged(new ChatVoiceChangedEvent(channelId, List.of(), true)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Without LiveKit nothing is called")
        void notConfigured_callsNothing() {
            // Arrange
            properties.setApiSecret("");

            // Act
            listener.onVoiceChanged(new ChatVoiceChangedEvent(channelId, List.of(), true));

            // Assert
            verifyNoInteractions(liveKitRoomClient);
        }
    }
}
