package com.korur.oba.apps.kazan.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Voice channels against the real schema and the whole request chain: that an admin creates one
 * with the stored type VOICE, that a request without a type still creates a text channel, that a
 * voice channel keeps the General purpose, that only admins and owners create one, and that a voice
 * channel takes no messages and lists none.
 */
class ChatVoiceChannelIT extends AbstractTenantIT {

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
    @DisplayName("An admin creates a public voice channel that every member lists as VOICE")
    void createVoiceChannel_asAdmin_storesTypeVoice() throws Exception {
        // Act
        String channelId = createChannel(admin, "{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");

        // Assert
        mockMvc.perform(in(tenant, get("/kazan/chat/channels"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + channelId + "')].type")
                        .value(hasItem("VOICE")));
    }

    @Test
    @DisplayName("A create request without a type creates a text channel")
    void createChannel_withoutType_storesTypeText() throws Exception {
        // Act and Assert
        mockMvc.perform(in(tenant, post("/kazan/chat/channels"), admin,
                        "{\"name\":\"release\",\"visibility\":\"PUBLIC\",\"purpose\":\"GENERAL\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("TEXT"));
    }

    @Test
    @DisplayName("A voice channel with the daily updates purpose is refused")
    void createVoiceChannel_withDailyUpdatesPurpose_answers422() throws Exception {
        // Act and Assert
        mockMvc.perform(in(tenant, post("/kazan/chat/channels"), admin, "{\"name\":\"Lounge\","
                        + "\"visibility\":\"PUBLIC\",\"purpose\":\"DAILY_UPDATES\",\"type\":\"VOICE\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_112"));
    }

    @Test
    @DisplayName("A member cannot create a voice channel")
    void createVoiceChannel_asMember_answers403() throws Exception {
        // Act and Assert
        mockMvc.perform(in(tenant, post("/kazan/chat/channels"), member, "{\"name\":\"Lounge\","
                        + "\"visibility\":\"PUBLIC\",\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A voice channel takes no message and lists none")
    void postMessage_inVoiceChannel_answers422AndListsNothing() throws Exception {
        // Arrange
        String channelId = createChannel(admin, "{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");
        MockMultipartFile message = new MockMultipartFile("message", "", MediaType.APPLICATION_JSON_VALUE,
                ("{\"content\":\"hello\",\"channelId\":\"" + channelId + "\",\"clientNonce\":\""
                        + UUID.randomUUID() + "\"}").getBytes());

        // Act
        mockMvc.perform(multipart("/kazan/chat/messages").file(message)
                        .with(member).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_113"));

        // Assert
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", channelId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", empty()));
    }

    private String createChannel(RequestPostProcessor caller, String body) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/chat/channels"), caller, body))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.id");
    }
}
