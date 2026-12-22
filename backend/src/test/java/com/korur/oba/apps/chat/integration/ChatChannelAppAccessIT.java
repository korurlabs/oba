package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.helper.ChatRealtimeDestinationAuthorizer;
import com.korur.oba.connect.realtime.dto.RealtimePrincipal;
import com.korur.oba.connect.realtime.util.RealtimeDestinationUtil;
import com.korur.oba.support.AbstractTenantIT;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Which channels a member may read follows the app the channel belongs to: the daily updates and pull
 * requests channels belong to Kazan, every other channel to Chat. A member who may open only one of the
 * two apps reads only that app's channels, over HTTP and over the realtime channel topics, and the other
 * app's channels answer as if they did not exist.
 */
class ChatChannelAppAccessIT extends AbstractTenantIT {

    @Autowired
    private ChatRealtimeDestinationAuthorizer chatAuthorizer;

    private Tenant tenant;
    private String generalChannelId;
    private String updatesChannelId;
    private String pullRequestsChannelId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String suffix = uniqueSuffix().substring(0, 8);
        generalChannelId = createChannel("general" + suffix, "GENERAL");
        updatesChannelId = createChannel("updates" + suffix, "DAILY_UPDATES");
        pullRequestsChannelId = createChannel("pulls" + suffix, "PULL_REQUESTS");
    }

    private String createChannel(String name, String purpose) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/chat/channels"), jwtOf(tenant.owner().getUser()),
                        "{\"name\":\"" + name + "\",\"visibility\":\"PUBLIC\",\"purpose\":\"" + purpose + "\"}"))
                .andExpect(status().is2xxSuccessful())
                .andReturn(), "$.data.id");
    }

    private void revokeFromEveryone(String app) {
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE "
                + "WHERE organization_id = ? AND app = ?::shrine_app_grant_app_enum",
                tenant.organization().getId(), app);
    }

    private RealtimePrincipal member() {
        return new RealtimePrincipal(tenant.member().getUser().getId(), tenant.organization().getId(),
                Instant.now().plusSeconds(600));
    }

    private String channelTopic(String channelId) {
        UUID organizationId = tenant.organization().getId();
        return RealtimeDestinationUtil.organizationTopic(organizationId,
                ChatConstant.CHAT_CHANNEL_TOPIC_SUFFIX_PREFIX + channelId);
    }

    @Test
    @DisplayName("A member with Chat but without Kazan reads a general channel, but not Updates or Pull Requests")
    void chatWithoutKazan_readsGeneralButNotThePurposeChannels() throws Exception {
        // Arrange: the organization withholds Kazan.
        revokeFromEveryone("KAZAN");

        // Act and Assert: the general channel is served, the purpose channels answer 404.
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", generalChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", updatesChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", pullRequestsChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound());

        // Assert: the realtime topics follow the same rule.
        assertTrue(chatAuthorizer.authorizeSubscribe(member(), channelTopic(generalChannelId)));
        assertFalse(chatAuthorizer.authorizeSubscribe(member(), channelTopic(updatesChannelId)));
        assertFalse(chatAuthorizer.authorizeSubscribe(member(), channelTopic(pullRequestsChannelId)));
    }

    @Test
    @DisplayName("A member with Kazan but without Chat reads Updates and Pull Requests, but not a general channel")
    void kazanWithoutChat_readsThePurposeChannelsButNotGeneral() {
        // Arrange: the organization withholds Chat.
        revokeFromEveryone("CHAT");

        // Act and Assert: the purpose channel topics are open, the general channel topic is not.
        assertTrue(chatAuthorizer.authorizeSubscribe(member(), channelTopic(updatesChannelId)));
        assertTrue(chatAuthorizer.authorizeSubscribe(member(), channelTopic(pullRequestsChannelId)));
        assertFalse(chatAuthorizer.authorizeSubscribe(member(), channelTopic(generalChannelId)));
    }
}
