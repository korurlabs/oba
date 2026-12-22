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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the read rule of a channel in a space over HTTP, in the unread counts and in the realtime check: a
 * member who does not read the space gets 404 and no unread row, a member of an assigned custom group reads it
 * until removed from the group, an agent is not reached through the Everyone group, and an admin reads every
 * space.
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

    @Autowired
    private ChatChannelQueryService chatChannelQueryService;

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
                        .value(hasItem(1)));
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
}
