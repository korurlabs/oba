package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the groups (sections) of a chat space over HTTP: an admin creates groups, which go last in the
 * space, renames one, and deletes one, whose channels then sit after the space's ungrouped channels, in
 * their order. A space takes at most 50 groups and a group needs a name. A member may not create a group,
 * and a group ID the organization does not have answers 404. A channel of the space carries a topic,
 * stored trimmed and cleared by an update without one.
 *
 * Bigger picture:
 * The channel column of the Chat client lists a space's ungrouped channels on top and then its groups,
 * so deleting a group must never hide its channels or mix up the order above them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-24
 */
@DisplayName("Chat space groups")
class ChatSpaceGroupIT extends AbstractTenantIT {

    private Tenant tenant;
    private UUID organizationId;
    private UUID spaceId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        spaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, ?, ?, ?)",
                spaceId, "Engineering", 5, organizationId);
    }

    private UUID createGroupAsAdmin(String name) throws Exception {
        mockMvc.perform(in(tenant, post("/chat/spaces/" + spaceId + "/groups"),
                        jwtOf(tenant.admin().getUser()), "{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(spaceId.toString()));
        return jdbcTemplate.queryForObject("SELECT id FROM kazan.chat_space_groups WHERE space_id = ? AND name = ?",
                UUID.class, spaceId, name);
    }

    private UUID insertGroup(UUID groupOrganizationId, UUID groupSpaceId, String name, int position) {
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_space_groups (id, name, position, space_id, organization_id) "
                + "VALUES (?, ?, ?, ?, ?)", groupId, name, position, groupSpaceId, groupOrganizationId);
        return groupId;
    }

    private UUID insertChannel(String name, UUID spaceGroupId, int position) {
        UUID channelId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id, space_id, space_group_id, position) "
                + "VALUES (?, ?, ?, 'TEXT', 'GENERAL', 'PUBLIC', ?, ?, ?, ?)",
                channelId, name, name + "-" + uniqueSuffix().substring(0, 8), organizationId, spaceId,
                spaceGroupId, position);
        return channelId;
    }

    @Test
    @DisplayName("Groups an admin creates go last in the space, and a rename stores the trimmed name")
    void createdGroups_goLastAndRenameIsStored() throws Exception {
        // Arrange: the admin creates two groups, one after the other.
        createGroupAsAdmin("Projects");
        UUID secondId = createGroupAsAdmin("Archive");

        // Act and Assert: the second group is renamed with spaces around the name, and the space lists both in order.
        mockMvc.perform(in(tenant, put("/chat/groups/" + secondId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"  Old projects \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[*].name").value(contains("Projects", "Old projects")))
                .andExpect(jsonPath("$.data.groups[*].position").value(contains(1, 2)));
    }

    @Test
    @DisplayName("Deleting a group moves its channels to the top of the space, after the ungrouped ones, in order")
    void deletedGroup_movesItsChannelsUp() throws Exception {
        // Arrange: one ungrouped channel at position 0 and a group holding two channels.
        UUID groupId = createGroupAsAdmin("Projects");
        UUID ungrouped = insertChannel("general", null, 0);
        UUID first = insertChannel("alpha", groupId, 0);
        UUID second = insertChannel("beta", groupId, 1);

        // Act: the admin deletes the group.
        mockMvc.perform(in(tenant, delete("/chat/groups/" + groupId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        // Assert: the two channels follow the ungrouped one in their order, in no group, and the group is deleted.
        List<UUID> order = jdbcTemplate.queryForList("SELECT id FROM kazan.chat_channels WHERE space_id = ? "
                + "ORDER BY position", UUID.class, spaceId);
        List<Integer> positions = jdbcTemplate.queryForList("SELECT position FROM kazan.chat_channels "
                + "WHERE space_id = ? ORDER BY position", Integer.class, spaceId);
        Integer stillGrouped = jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.chat_channels "
                + "WHERE space_id = ? AND space_group_id IS NOT NULL", Integer.class, spaceId);
        assertThat(order).containsExactly(ungrouped, first, second);
        assertThat(positions).containsExactly(0, 1, 2);
        assertThat(stillGrouped).isZero();
        Boolean deleted = jdbcTemplate.queryForObject("SELECT deleted FROM kazan.chat_space_groups WHERE id = ?",
                Boolean.class, groupId);
        assertThat(deleted).isTrue();
    }

    @Test
    @DisplayName("A member may not create a group")
    void member_mayNotCreateAGroup() throws Exception {
        // Act and Assert: the member is refused for the role.
        mockMvc.perform(in(tenant, post("/chat/spaces/" + spaceId + "/groups"), jwtOf(tenant.member().getUser()),
                        "{\"name\":\"Mine\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    @Test
    @DisplayName("A group the organization does not have answers 404 with the group code")
    void unknownGroup_isNotFound() throws Exception {
        // Act and Assert: deleting a group ID that names no group answers 404.
        mockMvc.perform(in(tenant, delete("/chat/groups/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_036"));
    }

    @Test
    @DisplayName("A group of another organization or a deleted group is not found for a rename")
    void foreignOrDeletedGroup_isNotFound() throws Exception {
        // Arrange: a group in a space of another organization, and a deleted group of this one.
        Tenant other = newTenant();
        UUID otherSpaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, ?, ?, ?)",
                otherSpaceId, "Outside", 0, other.organization().getId());
        UUID foreignGroupId = insertGroup(other.organization().getId(), otherSpaceId, "Outsiders", 1);
        UUID deletedGroupId = createGroupAsAdmin("Former");
        jdbcTemplate.update("UPDATE kazan.chat_space_groups SET deleted = true WHERE id = ?", deletedGroupId);

        // Act and Assert: each answers as a missing group.
        mockMvc.perform(in(tenant, put("/chat/groups/" + foreignGroupId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Mine\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_036"));
        mockMvc.perform(in(tenant, put("/chat/groups/" + deletedGroupId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Mine\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_036"));
    }

    @Test
    @DisplayName("A space with 50 groups takes no further group")
    void fiftyGroups_refuseTheNext() throws Exception {
        // Arrange: the space holds 50 live groups.
        for (int position = 1; position <= 50; position++) {
            insertGroup(organizationId, spaceId, "Group " + position, position);
        }

        // Act and Assert: the 51st group is refused with the limit code.
        mockMvc.perform(in(tenant, post("/chat/spaces/" + spaceId + "/groups"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"One more\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_124"));
    }

    @Test
    @DisplayName("A blank group name is refused")
    void blankName_isRefused() throws Exception {
        // Act and Assert: the create is refused by the request validation.
        mockMvc.perform(in(tenant, post("/chat/spaces/" + spaceId + "/groups"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"  \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("A channel topic is stored trimmed, an update without one clears it, and a blank one is refused")
    void channelTopic_isStoredTrimmedAndClearedByAnUpdateWithoutOne() throws Exception {
        // Arrange: the admin creates a channel in the space with spaces around its topic.
        String channelId = read(mockMvc.perform(in(tenant, post("/chat/channels"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"release\",\"purpose\":\"GENERAL\",\"spaceId\":\"" + spaceId
                                + "\",\"topic\":\"  Release planning \"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.topic").value("Release planning"))
                .andReturn(), "$.data.id");

        // Act: the admin updates the channel without a topic.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"release\",\"purpose\":\"GENERAL\"}"))
                .andExpect(status().isOk());

        // Assert: the stored topic is gone, and a blank topic is refused by the request validation.
        String topic = jdbcTemplate.queryForObject("SELECT topic FROM kazan.chat_channels WHERE id = ?",
                String.class, UUID.fromString(channelId));
        assertThat(topic).isNull();
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"release\",\"purpose\":\"GENERAL\",\"topic\":\"  \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }
}
