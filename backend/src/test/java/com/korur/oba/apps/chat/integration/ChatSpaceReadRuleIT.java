package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.signal.ChatChannelSignal;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.connect.realtime.util.RealtimeDestinationUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the read rule of a channel in a space over HTTP, in the unread counts and in the realtime check: a
 * member who does not read the space gets 404 and no unread row, a member of an assigned custom group reads it
 * until removed from the group, an agent is not reached through the Everyone group, an admin reads every
 * space, a channel change reaches only the space's readers, and the space's member list shows only to them.
 *
 * Bigger picture:
 * Spaces replace private channels, so a space's channels must stay hidden from everyone who is neither on its
 * list, nor in one of its groups, nor owner or admin.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Read rule of the channels in a space")
class ChatSpaceReadRuleIT extends AbstractTenantIT {

    private static final long SIGNAL_DEADLINE = 10_000;
    private static final long QUIET_PERIOD = 1_500;

    @Autowired
    private ChatChannelQueryService chatChannelQueryService;

    @Autowired
    private RealtimeSignalBus realtimeSignalBus;

    private Tenant tenant;
    private UUID organizationId;
    private UUID spaceId;
    private String channelId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        spaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) "
                + "VALUES (?, 'Board', 1, ?)", spaceId, organizationId);
        UUID channel = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id, space_id) VALUES (?, 'Board', ?, 'TEXT', 'GENERAL', 'PUBLIC', ?, ?)",
                channel, "board-" + uniqueSuffix().substring(0, 8), organizationId, spaceId);
        channelId = channel.toString();
    }

    private void postMessageAsOwner() {
        jdbcTemplate.update("INSERT INTO kazan.chat_messages (id, channel_id, organization_id, author_id, content) "
                + "VALUES (?, ?::uuid, ?, ?, 'Board notes.')", UUID.randomUUID(), channelId, organizationId,
                tenant.owner().getUser().getId());
    }

    private UUID assignCustomGroupWith(User user) {
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organization_groups (id, organization_id, name, type) "
                + "VALUES (?, ?, ?, 'CUSTOM'::shrine_organization_group_type_enum)", groupId, organizationId,
                "Board " + uniqueSuffix().substring(0, 8));
        jdbcTemplate.update("INSERT INTO shrine.organization_group_members (group_id, user_id) VALUES (?, ?)",
                groupId, user.getId());
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (space_id, group_id) VALUES (?, ?)",
                spaceId, groupId);
        return groupId;
    }

    private void assignEveryone() {
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (space_id, group_id) "
                + "SELECT ?, g.id FROM shrine.organization_groups g WHERE g.organization_id = ? "
                + "AND g.type = 'EVERYONE'::shrine_organization_group_type_enum AND g.deleted = false",
                spaceId, organizationId);
    }

    @Test
    @DisplayName("A member who does not read the space gets 404 for its channel and no unread row")
    void nonReader_getsNotFoundAndNoUnread() throws Exception {
        // Arrange: the space has no member and no group; the owner writes in its channel.
        postMessageAsOwner();

        // Act and Assert: the channel answers 404, the unread counts leave it out, the realtime check refuses.
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, get("/chat/unread"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.channels[*].channelId").value(not(hasItem(channelId))));
        mockMvc.perform(in(tenant, get("/chat/channels"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(channelId))));
        assertFalse(chatChannelQueryService.canRead(organizationId, tenant.member().getUser().getId(),
                UUID.fromString(channelId)));
    }

    @Test
    @DisplayName("A member of an assigned custom group reads the space and loses it when removed from the group")
    void customGroupMember_readsUntilRemovedFromTheGroup() throws Exception {
        // Arrange: the member is in a custom group assigned to the space; the owner writes after that.
        User member = tenant.member().getUser();
        UUID groupId = assignCustomGroupWith(member);
        postMessageAsOwner();

        // Act and Assert: the member reads the channel and counts its message as unread.
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId), jwtOf(member), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/chat/unread"), jwtOf(member), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.channels[?(@.channelId == '" + channelId + "')].unread")
                        .value(hasItem(1)))
                .andExpect(jsonPath("$.data.channels[?(@.channelId == '" + channelId + "')].spaceId")
                        .value(hasItem(spaceId.toString())));
        assertTrue(chatChannelQueryService.canRead(organizationId, member.getId(), UUID.fromString(channelId)));

        // Act: the member leaves the group, as the group service does.
        jdbcTemplate.update("UPDATE shrine.organization_group_members SET deleted = TRUE "
                + "WHERE group_id = ? AND user_id = ?", groupId, member.getId());

        // Assert: the channel is gone for the member.
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId), jwtOf(member), null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, get("/chat/unread"), jwtOf(member), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.channels[*].channelId").value(not(hasItem(channelId))));
        assertFalse(chatChannelQueryService.canRead(organizationId, member.getId(), UUID.fromString(channelId)));
    }

    @Test
    @DisplayName("The Everyone group reaches a human member but not an agent")
    void everyoneGroup_reachesHumansButNotAgents() {
        // Arrange: the space carries the Everyone group; an agent of the organization may open Chat.
        assignEveryone();
        UUID agentId = UUID.fromString(createAgent(tenant, "Scout", AgentFlow.API, AgentProvider.OPENAI, "CHAT"));

        // Act
        boolean humanReads = chatChannelQueryService.canRead(organizationId, tenant.member().getUser().getId(),
                UUID.fromString(channelId));
        boolean agentReads = chatChannelQueryService.canRead(organizationId, agentId, UUID.fromString(channelId));

        // Assert
        assertTrue(humanReads);
        assertFalse(agentReads);
    }

    @Test
    @DisplayName("An admin reads the channel of a space they are not a member of")
    void admin_readsEverySpace() throws Exception {
        // Arrange: the space has no member and no group; the owner writes in its channel.
        postMessageAsOwner();
        User admin = tenant.admin().getUser();

        // Act and Assert: the admin reads, lists and counts the channel.
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId), jwtOf(admin), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/chat/channels"), jwtOf(admin), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(channelId)));
        mockMvc.perform(in(tenant, get("/chat/unread"), jwtOf(admin), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.channels[*].channelId").value(hasItem(channelId)));
        assertTrue(chatChannelQueryService.canRead(organizationId, admin.getId(), UUID.fromString(channelId)));
    }

    @Test
    @DisplayName("A change of a space channel reaches the readers of its space, never a non-reader or the organization")
    void spaceChannelChange_reachesOnlyTheReadersOfItsSpace() throws Exception {
        // Arrange: the admin reads every space; the member is on no list and in no group of it.
        User admin = tenant.admin().getUser();
        User member = tenant.member().getUser();
        ChatChannelSignal signal = new ChatChannelSignal(ChatConstant.SIGNAL_CHANNEL_CHANGED,
                UUID.fromString(channelId));
        String organizationTopic = RealtimeDestinationUtil.organizationTopic(organizationId,
                ChatConstant.CHAT_TOPIC_SUFFIX);

        // Act: the admin renames the channel.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(admin),
                        "{\"name\":\"Board notes\",\"purpose\":\"GENERAL\"}"))
                .andExpect(status().isOk());

        // Assert: the admin's queue gets the change; the member and the organization topic never do.
        verify(realtimeSignalBus, timeout(SIGNAL_DEADLINE)).publishToUser(admin.getId(), organizationId,
                ChatConstant.CHAT_USER_QUEUE, signal);
        verify(realtimeSignalBus, after(QUIET_PERIOD).never()).publishToUser(eq(member.getId()), any(), any(),
                eq(signal));
        verify(realtimeSignalBus, never()).publishToTopic(eq(organizationTopic), eq(signal));
    }

    @Test
    @DisplayName("The member list of a space shows its readers to a reader and answers 404 to a non-reader")
    void membersOfASpace_areListedOnlyToItsReaders() throws Exception {
        // Arrange
        User member = tenant.member().getUser();

        // Act and Assert: before the member reads the space, it answers as a missing space.
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", spaceId.toString()), jwtOf(member), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));

        // Act: the member joins a group assigned to the space.
        assignCustomGroupWith(member);

        // Assert: the member now sees the space's readers, the member included.
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", spaceId.toString()), jwtOf(member), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].userId").value(hasItem(member.getId().toString())));
    }
}
