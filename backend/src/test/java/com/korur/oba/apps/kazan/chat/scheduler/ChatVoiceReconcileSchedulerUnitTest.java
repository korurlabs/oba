package com.korur.oba.apps.kazan.chat.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceQueryService;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceService;
import com.korur.oba.connect.livekit.exception.ExceptionDomainLiveKitError;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class ChatVoiceReconcileSchedulerUnitTest {

    @Mock
    private ChatVoiceService chatVoiceService;
    @Mock
    private ChatVoiceQueryService chatVoiceQueryService;
    @Mock
    private LoggingService loggingService;

    private final LiveKitProperties properties = new LiveKitProperties();
    private ChatVoiceReconcileScheduler scheduler;

    @BeforeEach
    void setUp() {
        properties.setPublicUrl("wss://livekit.example.test");
        properties.setInternalUrl("http://livekit-service:7880");
        properties.setApiKey("kazan-test");
        properties.setApiSecret("a-livekit-api-secret-of-at-least-32-bytes");
        scheduler = new ChatVoiceReconcileScheduler(chatVoiceService, chatVoiceQueryService, properties,
                loggingService);
    }

    @Nested
    @DisplayName("Reconciling every occupied voice channel and every open room")
    class ReconcileChannels {

        @Test
        @DisplayName("A channel that fails is logged and the other channels are still checked")
        void failingChannel_doesNotStopTheRound() {
            // Arrange: two occupied channels; LiveKit fails for the first.
            UUID failing = UUID.randomUUID();
            UUID healthy = UUID.randomUUID();
            when(chatVoiceQueryService.listOccupiedChannelIds()).thenReturn(List.of(failing, healthy));
            doThrow(new BadGatewayException(ExceptionDomainLiveKitError.UPS_LIVEKIT_UNAVAILABLE))
                    .when(chatVoiceService).reconcileChannel(failing);

            // Act
            scheduler.reconcileChannels();

            // Assert
            verify(chatVoiceService).reconcileChannel(healthy);
        }

        @Test
        @DisplayName("A channel LiveKit holds an open room for is checked once, with or without participants")
        void openRoom_isChecked() {
            // Arrange: one channel is occupied and has a room; another has only an open room.
            UUID occupied = UUID.randomUUID();
            UUID roomOnly = UUID.randomUUID();
            when(chatVoiceQueryService.listOccupiedChannelIds()).thenReturn(List.of(occupied));
            when(chatVoiceService.listOpenRoomChannelIds()).thenReturn(List.of(occupied, roomOnly));

            // Act
            scheduler.reconcileChannels();

            // Assert
            verify(chatVoiceService, times(1)).reconcileChannel(occupied);
            verify(chatVoiceService).reconcileChannel(roomOnly);
        }

        @Test
        @DisplayName("When LiveKit cannot list its rooms the error is logged and the occupied channels are still checked")
        void roomsUnlisted_checksOccupiedChannels() {
            // Arrange: one occupied channel; LiveKit refuses to list its rooms.
            UUID occupied = UUID.randomUUID();
            BadGatewayException listFailure = new BadGatewayException(ExceptionDomainLiveKitError.UPS_LIVEKIT_UNAVAILABLE);
            when(chatVoiceQueryService.listOccupiedChannelIds()).thenReturn(List.of(occupied));
            when(chatVoiceService.listOpenRoomChannelIds()).thenThrow(listFailure);

            // Act
            scheduler.reconcileChannels();

            // Assert: the occupied channel is checked and the failed list is logged as an error.
            verify(chatVoiceService).reconcileChannel(occupied);
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SCHEDULER),
                    eq(ChatExceptionLogConstant.CHAT_VOICE_ROOMS_LIST_FAILED), same(listFailure));
        }

        @Test
        @DisplayName("Without LiveKit the round does not run")
        void notConfigured_doesNothing() {
            // Arrange
            properties.setApiSecret("");

            // Act
            scheduler.reconcileChannels();

            // Assert
            verifyNoInteractions(chatVoiceQueryService, chatVoiceService);
        }
    }
}
