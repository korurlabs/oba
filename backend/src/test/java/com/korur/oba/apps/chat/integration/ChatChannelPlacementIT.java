package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.signal.ChatChannelSignal;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves where a channel sits over HTTP: a channel moved to another space is read by the new space's readers
 * and no longer by the old space's, who still hear of the move; a group of another space is refused with
 * 422 KAZ_VAL_126 and moves nothing; a new channel goes after the last channel of its group; an update
 * without a version keeps a grouped channel in its group, one with a version and no group lists it after
 * the space's ungrouped channels, and a member may not do either.
 *
 * Bigger picture:
 * A space decides who reads its channels, so moving a channel between spaces must hand it to exactly the
 * readers of the new space at once, and the channel column must keep the order the admins arranged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 */
@DisplayName("Placement of a channel in spaces and groups")
class ChatChannelPlacementIT extends AbstractTenantIT {

    private static final long SIGNAL_DEADLINE = 10_000;

    @Autowired
    private ChatChannelQueryService chatChannelQueryService;

    @Autowired
    private RealtimeSignalBus realtimeSignalBus;

    private Tenant tenant;
    private UUID organizationId;
    private UUID oldSpaceId;
    private UUID newSpaceId;
    private UUID channelId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        oldSpaceId = insertSpace("Board", 5);
        newSpaceId = insertSpace("Team", 6);
        channelId = insertChannel("board", oldSpaceId, null, 0);
    }

    // A live space of the tenant's organization with the given name and place in the space order.
    private UUID insertSpace(String name, int position) {
        UUID spaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, ?, ?, ?)",
                spaceId, name, position, organizationId);
        return spaceId;
    }

    // A group with the given name at the top of the given space.
    private UUID insertGroup(UUID spaceId, String name) {
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_space_groups (id, name, position, space_id, organization_id) "
                + "VALUES (?, ?, 0, ?, ?)", groupId, name, spaceId, organizationId);
        return groupId;
    }

    // A public General text channel in the given space and group at the given position, with a unique slug.
    private UUID insertChannel(String name, UUID spaceId, UUID spaceGroupId, int position) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id, space_id, space_group_id, position) "
                + "VALUES (?, ?, ?, 'TEXT', 'GENERAL', 'PUBLIC', ?, ?, ?, ?)",
                id, name, name + "-" + uniqueSuffix().substring(0, 8), organizationId, spaceId, spaceGroupId,
                position);
        return id;
    }

    // Names the user on the space, so the user reads its channels.
    private void nameOnSpace(UUID spaceId, User user) {
        jdbcTemplate.update("INSERT INTO kazan.chat_space_members (space_id, user_id) VALUES (?, ?)", spaceId,
                user.getId());
    }

    // An update body that keeps the name and purpose, names the stored version and moves the channel to the space.
    private String moveBody(UUID spaceId) {
        return "{\"name\":\"board\",\"purpose\":\"GENERAL\",\"version\":0,\"spaceId\":\"" + spaceId + "\"}";
    }

    @Test
    @DisplayName("A moved channel goes after the last ungrouped channel of the new space")
    void moveToAnotherSpace_goesLastAtTheTopOfTheNewSpace() throws Exception {
        // Arrange: the new space has an ungrouped channel at position 3.
        insertChannel("team", newSpaceId, null, 3);

        // Act and Assert: the admin moves the channel, which now sits in the new space at position 4.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()),
                        moveBody(newSpaceId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.spaceId").value(newSpaceId.toString()))
                .andExpect(jsonPath("$.data.position").value(4));
    }

    @Test
    @DisplayName("A reader of the old space loses a moved channel at once")
    void moveToAnotherSpace_oldReaderLosesTheChannel() throws Exception {
        // Arrange: the member reads only the old space, and so reads the channel.
        User member = tenant.member().getUser();
        nameOnSpace(oldSpaceId, member);
        assertTrue(chatChannelQueryService.canRead(organizationId, member.getId(), channelId));

        // Act: the admin moves the channel to the new space.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()),
                        moveBody(newSpaceId)))
                .andExpect(status().isOk());

        // Assert: the member can no longer read the channel's messages.
        assertFalse(chatChannelQueryService.canRead(organizationId, member.getId(), channelId));
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId.toString()), jwtOf(member),
                        null))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("A reader of the old space still hears of the move on the user queue")
    void moveToAnotherSpace_oldReaderHearsOfTheMove() throws Exception {
        // Arrange: the member reads only the old space.
        User member = tenant.member().getUser();
        nameOnSpace(oldSpaceId, member);
        ChatChannelSignal signal = new ChatChannelSignal(ChatConstant.SIGNAL_CHANNEL_CHANGED, channelId);

        // Act: the admin moves the channel to the new space.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()),
                        moveBody(newSpaceId)))
                .andExpect(status().isOk());

        // Assert: the member's queue gets the change after the commit.
        verify(realtimeSignalBus, timeout(SIGNAL_DEADLINE)).publishToUser(member.getId(), organizationId,
                ChatConstant.CHAT_USER_QUEUE, signal);
    }

    @Test
    @DisplayName("A reader of the new space gains a moved channel")
    void moveToAnotherSpace_newReaderGainsTheChannel() throws Exception {
        // Arrange: the member reads only the new space.
        User member = tenant.member().getUser();
        nameOnSpace(newSpaceId, member);
        assertFalse(chatChannelQueryService.canRead(organizationId, member.getId(), channelId));

        // Act: the admin moves the channel to the new space.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()),
                        moveBody(newSpaceId)))
                .andExpect(status().isOk());

        // Assert: the member can read the channel's messages.
        assertTrue(chatChannelQueryService.canRead(organizationId, member.getId(), channelId));
        mockMvc.perform(in(tenant, get("/chat/messages").param("channelId", channelId.toString()), jwtOf(member),
                        null))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A group of another space is refused with 422 and the channel stays where it is")
    void groupOfAnotherSpace_isRefused() throws Exception {
        // Arrange: a group of the new space, while the channel sits in the old one.
        UUID otherGroupId = insertGroup(newSpaceId, "Projects");
        String body = "{\"name\":\"board\",\"purpose\":\"GENERAL\",\"version\":0,\"spaceId\":\"" + oldSpaceId
                + "\",\"spaceGroupId\":\"" + otherGroupId + "\"}";

        // Act: the admin tries to put the channel into that group, which is refused with 422 KAZ_VAL_126.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()), body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_126"));

        // Assert: the stored channel is still in no group.
        UUID storedGroup = jdbcTemplate.queryForObject("SELECT space_group_id FROM kazan.chat_channels WHERE id = ?",
                UUID.class, channelId);
        assertThat(storedGroup).isNull();
    }

    @Test
    @DisplayName("A new channel goes after the last channel of its group")
    void newChannel_goesLastInItsGroup() throws Exception {
        // Arrange: the group holds a channel at position 2.
        UUID groupId = insertGroup(oldSpaceId, "Projects");
        insertChannel("roadmap", oldSpaceId, groupId, 2);
        String body = "{\"name\":\"release\",\"purpose\":\"GENERAL\",\"spaceId\":\"" + oldSpaceId
                + "\",\"spaceGroupId\":\"" + groupId + "\"}";

        // Act and Assert: the admin creates a channel in the group, which is stored at position 3.
        mockMvc.perform(in(tenant, post("/chat/channels"), jwtOf(tenant.admin().getUser()), body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.spaceGroupId").value(groupId.toString()))
                .andExpect(jsonPath("$.data.position").value(3));
    }

    @Test
    @DisplayName("Without a version a grouped channel keeps its group; with one and no group it goes last ungrouped")
    void nullGroupWithVersion_ungroupsWithinTheSpace() throws Exception {
        // Arrange: the channel sits in a group; the space's ungrouped channels end at position 1.
        UUID groupId = insertGroup(oldSpaceId, "Projects");
        jdbcTemplate.update("UPDATE kazan.chat_channels SET space_group_id = ?, position = 0 WHERE id = ?", groupId,
                channelId);
        insertChannel("general", oldSpaceId, null, 1);
        String keepBody = "{\"name\":\"board\",\"purpose\":\"GENERAL\",\"spaceGroupId\":null}";

        // Act and Assert: a rename without a version, as installed mobile apps send it, keeps the group.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()), keepBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.spaceGroupId").value(groupId.toString()));
        // The full update names the version the rename left and the channel's own space, without a group.
        Long version = jdbcTemplate.queryForObject("SELECT version FROM kazan.chat_channels WHERE id = ?", Long.class,
                channelId);
        String ungroupBody = "{\"name\":\"board\",\"purpose\":\"GENERAL\",\"version\":" + version
                + ",\"spaceId\":\"" + oldSpaceId + "\",\"spaceGroupId\":null}";

        // Act and Assert: a member may not take the channel out of its group.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.member().getUser()), ungroupBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));

        // Act and Assert: the admin's full update lists the channel at the top of the same space, last.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()), ungroupBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.spaceGroupId").value(nullValue()))
                .andExpect(jsonPath("$.data.position").value(2));
        UUID storedSpace = jdbcTemplate.queryForObject("SELECT space_id FROM kazan.chat_channels WHERE id = ?",
                UUID.class, channelId);
        assertThat(storedSpace).isEqualTo(oldSpaceId);
    }
}
