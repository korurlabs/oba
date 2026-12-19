package com.korur.oba.apps.kazan.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * The LiveKit webhook through the whole request chain, with LiveKit not configured as in every test
 * environment: the path deployed for LiveKit's webhook URL lands on its own chain, which refuses every call
 * while there is no secret to verify it with, a user's token included.
 */
class ChatVoiceWebhookIT extends AbstractTenantIT {

    private static final String WEBHOOK_PATH = "/kazan/integrations/livekit/webhook";
    private static final String BODY = "{\"event\":\"room_finished\",\"room\":{\"name\":\"kazan-voice-1\"}}";

    @Test
    @DisplayName("Without LiveKit configured a webhook is refused with 401")
    void receiveWebhook_withoutLiveKit_answers401() throws Exception {
        // Act and Assert
        mockMvc.perform(post(WEBHOOK_PATH)
                        .header("Authorization", "eyJhbGciOiJIUzI1NiJ9.e30.c2lnbmF0dXJl")
                        .contentType(MediaType.parseMediaType("application/webhook+json"))
                        .content(BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A user's token does not open the webhook")
    void receiveWebhook_withUserToken_answers401() throws Exception {
        // Arrange
        Tenant tenant = newTenant();

        // Act and Assert
        mockMvc.perform(post(WEBHOOK_PATH)
                        .with(jwtOf(tenant.owner().getUser()))
                        .contentType(MediaType.parseMediaType("application/webhook+json"))
                        .content(BODY))
                .andExpect(status().isUnauthorized());
    }
}
