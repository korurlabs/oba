package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.helper.ChatRealtimeDestinationAuthorizer;
import com.korur.oba.connect.realtime.dto.RealtimePrincipal;
import com.korur.oba.connect.realtime.util.RealtimeDestinationUtil;
import com.korur.oba.support.AbstractTenantIT;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Which channels a member may read follows the app the channel belongs to: the daily updates and pull
 * requests channels belong to Kazan, every other channel to Chat.
 *
 * Bigger picture:
 * A member who may open Chat but not Kazan reads a general channel on /chat and subscribes to its
 * realtime topic, gets 404 for the purpose channels on /chat, cannot subscribe to their topics, and has
 * no unread count for the Updates channel. Every message, channel list and thread
 * endpoint of /kazan/chat refuses that member with 403.
 *
 * A member who may open Kazan but not Chat reads the Updates and Pull Requests channels on /kazan/chat
 * and subscribes to their topics, gets 404 for a general channel on /kazan/chat and cannot subscribe to
 * its topic. Every message, channel list and thread endpoint of /chat refuses that
 * member with 403, the Updates channel included.
 *
 * A member who may open both apps reads a general channel on both /kazan/chat and /chat.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
class ChatChannelAppAccessIT extends AbstractTenantIT {

    private static final String APP_ACCESS_DENIED = "APP_SEC_001";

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

    private void sendAsOwner(String channelId, String content) throws Exception {
        MockMultipartFile message = new MockMultipartFile("message", "", MediaType.APPLICATION_JSON_VALUE,
                ("{\"content\":\"" + content + "\",\"channelId\":\"" + channelId
                        + "\",\"clientNonce\":\"" + UUID.randomUUID() + "\"}").getBytes());
        mockMvc.perform(multipart("/kazan/chat/messages").file(message)
                        .with(jwtOf(tenant.owner().getUser())).header("X-Organization-ID", tenant.id()))
                .andExpect(status().is2xxSuccessful());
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

    /**
     * Purpose:
     * Calls each of the 16 message handlers and the 10 channel list and thread handlers under the prefix as
     * the member and expects the app refusal.
     *
     * Bigger picture:
     * The app check runs before the arguments are bound, so a random message or thread id and no body reach it, and
     * a handler moved to the wrong app fails here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param prefix the path the handlers are served on, /kazan/chat or /chat
     */
    private void expectAppAccessDenied(String prefix) throws Exception {
        String message = prefix + "/messages/" + UUID.randomUUID();
        expectRefused(get(prefix + "/messages"));
        expectRefused(get(message));
        expectRefused(multipart(prefix + "/messages"));
        expectRefused(post(message + "/forward"));
        expectRefused(put(message));
        expectRefused(delete(message));
        expectRefused(post(message + "/reactions"));
        expectRefused(delete(message + "/reactions"));
        expectRefused(put(message + "/pin"));
        expectRefused(delete(message + "/pin"));
        expectRefused(get(prefix + "/pins"));
        expectRefused(get(prefix + "/search"));
        expectRefused(get(prefix + "/members"));
        expectRefused(get(prefix + "/unread"));
        expectRefused(get(prefix + "/read-receipts"));
        expectRefused(put(prefix + "/read-state"));
        expectRefused(get(prefix + "/channels"));
        expectRefused(get(prefix + "/channels/latest-messages"));
        expectRefused(get(prefix + "/threads"));
        expectRefused(post(prefix + "/threads"));
        String thread = prefix + "/threads/" + UUID.randomUUID();
        expectRefused(get(thread));
        expectRefused(put(thread));
        expectRefused(put(thread + "/status"));
        expectRefused(get(thread + "/messages"));
        expectRefused(put(thread + "/membership"));
        expectRefused(delete(thread + "/membership"));
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> void expectRefused(B request) throws Exception {
        mockMvc.perform(in(tenant, request, jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(APP_ACCESS_DENIED));
    }

    @Test
    @DisplayName("A member with Chat but without Kazan reads a general channel, but not Updates or Pull Requests")
    void chatWithoutKazan_readsGeneralButNotThePurposeChannels() throws Exception {
        // Arrange: the organization withholds Kazan.
        revokeFromEveryone("KAZAN");

        // Act and Assert: the general channel is served, the purpose channels answer 404.
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", generalChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", updatesChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", pullRequestsChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound());

        // Assert: the realtime topics follow the same rule.
        assertTrue(chatAuthorizer.authorizeSubscribe(member(), channelTopic(generalChannelId)));
        assertFalse(chatAuthorizer.authorizeSubscribe(member(), channelTopic(updatesChannelId)));
        assertFalse(chatAuthorizer.authorizeSubscribe(member(), channelTopic(pullRequestsChannelId)));
    }

    @Test
    @DisplayName("A member with Chat but without Kazan gets no unread count for the Updates channel")
    void chatWithoutKazan_hasNoUnreadCountForUpdates() throws Exception {
        // Arrange: unread messages in the general and the Updates channel, then the organization withholds Kazan.
        sendAsOwner(generalChannelId, "Lunch at noon?");
        sendAsOwner(updatesChannelId, "Shipped the release");
        revokeFromEveryone("KAZAN");

        // Act and Assert: the general channel counts, the Updates channel has no row.
        mockMvc.perform(in(tenant, get("/chat/unread"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.channels[?(@.id == '" + generalChannelId + "')].unread")
                        .value(hasItem(1)))
                .andExpect(jsonPath("$.data.channels[*].id", not(hasItem(updatesChannelId))));
    }

    @Test
    @DisplayName("A member with Kazan but without Chat reads Updates and Pull Requests, but not a general channel")
    void kazanWithoutChat_readsThePurposeChannelsButNotGeneral() throws Exception {
        // Arrange: the organization withholds Chat.
        revokeFromEveryone("CHAT");

        // Act and Assert: the purpose channels are served on /kazan/chat, the general channel answers 404.
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", updatesChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", pullRequestsChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", generalChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound());

        // Assert: the channel list and the thread list of /kazan/chat show the purpose channels only.
        mockMvc.perform(in(tenant, get("/kazan/chat/channels"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(updatesChannelId)))
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(generalChannelId))));
        mockMvc.perform(in(tenant, get("/kazan/chat/threads").param("channelId", updatesChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/kazan/chat/threads").param("channelId", generalChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound());

        // Assert: the purpose channel topics are open, the general channel topic is not.
        assertTrue(chatAuthorizer.authorizeSubscribe(member(), channelTopic(updatesChannelId)));
        assertTrue(chatAuthorizer.authorizeSubscribe(member(), channelTopic(pullRequestsChannelId)));
        assertFalse(chatAuthorizer.authorizeSubscribe(member(), channelTopic(generalChannelId)));
    }

    @Test
    @DisplayName("A member with Kazan and Chat reads a general channel on both /kazan/chat and /chat")
    void kazanAndChat_readsAGeneralChannelOnBothPaths() throws Exception {
        // Act and Assert: both paths serve the same channel.
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", generalChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", generalChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("The /kazan/chat message, channel list and thread endpoints need Kazan: a member with only Chat is refused there")
    void kazanChatMessageEndpoints_withoutKazan_answer403AppAccessDenied() throws Exception {
        // Arrange: the organization withholds Kazan.
        revokeFromEveryone("KAZAN");

        // Act and Assert: every message, channel list and thread endpoint of /kazan/chat refuses before any channel is looked at.
        expectAppAccessDenied("/kazan/chat");
    }

    @Test
    @DisplayName("The /chat message, channel list and thread endpoints need Chat: a member with only Kazan is refused there")
    void chatMessageEndpoints_withoutChat_answer403AppAccessDenied() throws Exception {
        // Arrange: the organization withholds Chat.
        revokeFromEveryone("CHAT");

        // Act and Assert: every message, channel list and thread endpoint of /chat refuses, the purpose channels included.
        expectAppAccessDenied("/chat");
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", updatesChannelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(APP_ACCESS_DENIED));
    }
}
