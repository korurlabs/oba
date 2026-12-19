package com.korur.oba.apps.kazan.chat.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.service.ChatVoiceQueryService;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceService;
import com.korur.oba.connect.livekit.exception.ExceptionDomainLiveKitError;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class ChatVoiceReconcileSchedulerUnitTest {

    @Mock
    private ChatVoiceService chatVoiceService;
    @Mock
    private ChatVoiceQueryService chatVoiceQueryService;

    private final LiveKitProperties properties = new LiveKitProperties();
    private ChatVoiceReconcileScheduler scheduler;

    @BeforeEach
    void setUp() {
        properties.setPublicUrl("wss://livekit.example.test");
        properties.setInternalUrl("http://livekit-service:7880");
        properties.setApiKey("kazan-test");
        properties.setApiSecret("a-livekit-api-secret-of-at-least-32-bytes");
        scheduler = new ChatVoiceReconcileScheduler(chatVoiceService, chatVoiceQueryService, properties,
                new LoggingService());
    }

    @Nested
    @DisplayName("Reconciling every occupied voice channel")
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
