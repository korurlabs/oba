package com.korur.oba.apps.kazan.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Joining a voice channel against the real schema and the whole request chain, with LiveKit not configured
 * as in every test environment: a reader of a voice channel learns that voice is unavailable, a text channel
 * has no room, and a private channel the caller is not on does not exist for them.
 */
class ChatVoiceTokenIT extends AbstractTenantIT {

    private Tenant tenant;
    private RequestPostProcessor admin;
    private RequestPostProcessor member;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        admin = jwtOf(tenant.admin().getUser());
        member = jwtOf(tenant.member().getUser());
    }

    @Test
    @DisplayName("A reader of a voice channel gets 503 while LiveKit is not configured")
    void issueToken_withoutLiveKit_answers503() throws Exception {
        // Arrange
        String channelId = createChannel("{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");

        // Act and Assert
        mockMvc.perform(in(tenant, post(tokenPath(channelId)), member, null))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("KAZ_UPS_003"));
    }

    @Test
    @DisplayName("A text channel has no room to join")
    void issueToken_forTextChannel_answers422() throws Exception {
        // Arrange
        String channelId = createChannel("{\"name\":\"release\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"TEXT\"}");

        // Act and Assert
        mockMvc.perform(in(tenant, post(tokenPath(channelId)), member, null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_114"));
    }

    @Test
    @DisplayName("A private voice channel the caller is not on is not found")
    void issueToken_forPrivateChannelWithoutMembership_answers404() throws Exception {
        // Arrange
        String channelId = createChannel("{\"name\":\"Board\",\"visibility\":\"PRIVATE\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");

        // Act and Assert
        mockMvc.perform(in(tenant, post(tokenPath(channelId)), member, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_015"));
    }

    @Test
    @DisplayName("A channel that does not exist is not found")
    void issueToken_forMissingChannel_answers404() throws Exception {
        // Act and Assert
        mockMvc.perform(in(tenant, post(tokenPath(UUID.randomUUID().toString())), member, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_015"));
    }

    @Test
    @DisplayName("A member of another organization is refused with the first organization's header")
    void issueToken_memberOfAnotherOrganizationWithForeignHeader_answers403() throws Exception {
        // Arrange
        String channelId = createChannel("{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");
        Tenant other = newTenant();
        RequestPostProcessor outsider = jwtOf(other.member().getUser());

        // Act and Assert
        mockMvc.perform(in(tenant, post(tokenPath(channelId)), outsider, null))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A voice channel of another organization is not found with the caller's own header")
    void issueToken_forChannelOfAnotherOrganization_answers404() throws Exception {
        // Arrange
        String channelId = createChannel("{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");
        Tenant other = newTenant();
        RequestPostProcessor outsider = jwtOf(other.member().getUser());

        // Act and Assert
        mockMvc.perform(in(other, post(tokenPath(channelId)), outsider, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_015"));
    }

    private String createChannel(String body) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/chat/channels"), admin, body))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.id");
    }

    private String tokenPath(String channelId) {
        return "/kazan/chat/voice/channels/" + channelId + "/token";
    }
}
