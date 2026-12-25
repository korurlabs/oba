package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.signal.ChatSpaceSignal;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves over HTTP that a change of an organization group's members reaches the chat spaces the group is
 * assigned to: a user an admin adds to the group reads the space's channel, a user the admin removes from
 * the group no longer reads it, and deleting the group takes it from its members. Each time the user hears
 * of it on their queue, which only the after-commit reaction of Chat sends.
 *
 * Bigger picture:
 * Group members are readers of a space, so the Ulak group pages decide who reads its channels; the change
 * must hold once committed and reach the client without a reload.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Chat spaces follow the members of their organization groups")
class ChatSpaceGroupMembershipIT extends AbstractTenantIT {

    private static final long SIGNAL_DEADLINE = 10_000;

    @Autowired
    private RealtimeSignalBus realtimeSignalBus;

    private Tenant tenant;
    private UUID organizationId;
    private UUID spaceId;
    private UUID groupId;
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
        // An empty custom group assigned to the space.
        groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organization_groups (id, organization_id, name, type) "
                + "VALUES (?, ?, ?, 'CUSTOM'::shrine_organization_group_type_enum)", groupId, organizationId,
                "Board " + uniqueSuffix().substring(0, 8));
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (space_id, group_id) VALUES (?, ?)",
                spaceId, groupId);
    }

    private String groupPath() {
        return "/organizations/" + organizationId + "/groups/" + groupId;
    }

    private void insertGroupMember(User user) {
        jdbcTemplate.update("INSERT INTO shrine.organization_group_members (group_id, user_id) VALUES (?, ?)",
                groupId, user.getId());
    }

    private void verifySpaceChangedReaches(User user) {
        verify(realtimeSignalBus, timeout(SIGNAL_DEADLINE)).publishToUser(user.getId(), organizationId,
                ChatConstant.CHAT_USER_QUEUE, new ChatSpaceSignal(ChatConstant.SIGNAL_SPACE_CHANGED, spaceId));
    }

    @Test
    @DisplayName("A user added to an assigned group reads the space's channel and hears of it")
    void addedToGroup_readsTheChannel() throws Exception {
        // Arrange: the member is in no group of the space, and so does not read its channel.
        User member = tenant.member().getUser();
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId), jwtOf(member), null))
                .andExpect(status().isNotFound());

        // Act: the admin adds the member to the group.
        mockMvc.perform(in(tenant, post(groupPath() + "/members"), jwtOf(tenant.admin().getUser()),
                        "{\"userIds\":[\"" + member.getId() + "\"]}"))
                .andExpect(status().is2xxSuccessful());

        // Assert: the member reads the channel and is told the space changed.
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId), jwtOf(member), null))
                .andExpect(status().isOk());
        verifySpaceChangedReaches(member);
    }

    @Test
    @DisplayName("A user removed from an assigned group no longer reads the space's channel and hears of it")
    void removedFromGroup_losesTheChannel() throws Exception {
        // Arrange: the member is in the group, and so reads the space's channel.
        User member = tenant.member().getUser();
        insertGroupMember(member);
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId), jwtOf(member), null))
                .andExpect(status().isOk());

        // Act: the admin removes the member from the group.
        mockMvc.perform(in(tenant, delete(groupPath() + "/members/" + member.getId()),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().is2xxSuccessful());

        // Assert: the channel is gone for the member, who is told the space changed.
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId), jwtOf(member), null))
                .andExpect(status().isNotFound());
        verifySpaceChangedReaches(member);
    }

    @Test
    @DisplayName("Deleting an assigned group takes the space's channel from its members, who hear of it")
    void groupDeleted_takesTheChannelFromItsMembers() throws Exception {
        // Arrange: the member is in the group, and so reads the space's channel.
        User member = tenant.member().getUser();
        insertGroupMember(member);
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId), jwtOf(member), null))
                .andExpect(status().isOk());

        // Act: the admin deletes the group.
        mockMvc.perform(in(tenant, delete(groupPath()), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().is2xxSuccessful());

        // Assert: the channel is gone for the member, who is told the space changed.
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId), jwtOf(member), null))
                .andExpect(status().isNotFound());
        verifySpaceChangedReaches(member);
    }
}
