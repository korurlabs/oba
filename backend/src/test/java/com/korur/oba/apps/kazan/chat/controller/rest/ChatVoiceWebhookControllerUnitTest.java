package com.korur.oba.apps.kazan.chat.controller.rest;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 4. Internal
import com.korur.oba.apps.kazan.chat.service.ChatVoiceService;
import com.korur.oba.connect.livekit.dto.LiveKitWebhookEvent;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The LiveKit webhook, dispatched through a standalone MockMvc so the body binds as the API reads it.
 */
@ExtendWith(MockitoExtension.class)
class ChatVoiceWebhookControllerUnitTest {

    @Mock
    private ChatVoiceService chatVoiceService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        mockMvc = MockMvcBuilders.standaloneSetup(new ChatVoiceWebhookController(chatVoiceService, loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    @Nested
    @DisplayName("receiveWebhook")
    class ReceiveWebhook {

        @Test
        @DisplayName("LiveKit's webhook JSON, with its own content type and the join time as a string, reaches the service")
        void liveKitBody_isBoundAndApplied() throws Exception {
            // Arrange: a join as LiveKit posts it, with fields Oba does not read.
            String body = "{\"event\":\"participant_joined\",\"id\":\"EV_1\",\"createdAt\":\"1766138400\","
                    + "\"room\":{\"sid\":\"RM_1\",\"name\":\"kazan-voice-1\"},"
                    + "\"participant\":{\"sid\":\"PA_1\",\"identity\":\"user-1\",\"joinedAt\":\"1766138400\","
                    + "\"state\":\"ACTIVE\"}}";

            // Act: post it.
            mockMvc.perform(post("/kazan/integrations/livekit/webhook")
                            .contentType(MediaType.parseMediaType("application/webhook+json"))
                            .content(body))
                    .andExpect(status().isOk());

            // Assert: the service gets the event, room and participant.
            ArgumentCaptor<LiveKitWebhookEvent> event = ArgumentCaptor.forClass(LiveKitWebhookEvent.class);
            verify(chatVoiceService).receiveWebhook(event.capture());
            assertThat(event.getValue()).isEqualTo(new LiveKitWebhookEvent("EV_1", "participant_joined",
                    new LiveKitWebhookEvent.Room("kazan-voice-1"),
                    new LiveKitWebhookEvent.Participant("PA_1", "user-1", 1_766_138_400L)));
        }
    }
}
