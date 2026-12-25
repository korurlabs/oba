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
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the groups (sections) of a chat space over HTTP: an admin creates groups, which go last in the
 * space, renames one, and deletes one, whose channels then sit after the space's ungrouped channels, in
 * their order. A space takes a limited number of groups and a group needs a name. A member may not
 * create a group, and a group id the organization does not have answers 404. A channel of the space
 * carries a topic, stored trimmed and cleared by an update without one. A rename based on an outdated
 * version answers 409, and two renames in a row each based on the version the previous one answered pass.
 *
 * Bigger picture:
 * The channel column of the Chat client lists a space's ungrouped channels on top and then its groups,
 * so deleting a group must never hide its channels or mix up the order above them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-25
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

    // The admin creates a group over HTTP; the answer is the space, so the new group's id is read back.
    private UUID createGroupAsAdmin(String name) throws Exception {
        mockMvc.perform(in(tenant, post("/chat/spaces/" + spaceId + "/groups"),
                        jwtOf(tenant.admin().getUser()), "{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(spaceId.toString()));
        return jdbcTemplate.queryForObject("SELECT id FROM kazan.chat_space_groups WHERE space_id = ? AND name = ?",
                UUID.class, spaceId, name);
    }

    // A live group stored directly, for a state the API would take many calls to reach.
    private UUID insertGroup(UUID groupOrganizationId, UUID groupSpaceId, String name, int position) {
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_space_groups (id, name, position, space_id, organization_id) "
                + "VALUES (?, ?, ?, ?, ?)", groupId, name, position, groupSpaceId, groupOrganizationId);
        return groupId;
    }

    // A live general channel of the space stored directly, in the given group or none, at the given position.
    private UUID insertChannel(String name, UUID spaceGroupId, int position) {
        UUID channelId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id, space_id, space_group_id, position) "
                + "VALUES (?, ?, ?, 'TEXT', 'GENERAL', 'PUBLIC', ?, ?, ?, ?)",
                channelId, name, name + "-" + uniqueSuffix().substring(0, 8), organizationId, spaceId,
                spaceGroupId, position);
        return channelId;
    }

    // The admin creates a channel in the space with the given topic; the new channel's id comes back.
    private String createChannelWithTopicAsAdmin(String topic) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/chat/channels"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"release\",\"purpose\":\"GENERAL\",\"spaceId\":\"" + spaceId
                                + "\",\"topic\":\"" + topic + "\"}"))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.id");
    }

    @Test
    @DisplayName("Groups an admin creates go last in the space")
    void createdGroups_goLast() throws Exception {
        // Arrange: the admin creates a first group.
        createGroupAsAdmin("Projects");

        // Act: the admin creates a second group.
        createGroupAsAdmin("Archive");

        // Assert: the space stores both, the second one after the first.
        assertThat(jdbcTemplate.queryForList("SELECT name FROM kazan.chat_space_groups WHERE space_id = ? "
                + "ORDER BY position", String.class, spaceId)).containsExactly("Projects", "Archive");
    }

    @Test
    @DisplayName("A rename stores the trimmed name and answers the space with the group in its place")
    void rename_storesTheTrimmedName() throws Exception {
        // Arrange: the admin creates two groups.
        createGroupAsAdmin("Projects");
        UUID secondId = createGroupAsAdmin("Archive");

        // Act and Assert: the second group is renamed with spaces around the name and keeps its place.
        mockMvc.perform(in(tenant, put("/chat/groups/" + secondId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"  Old projects \",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[*].name").value(contains("Projects", "Old projects")))
                .andExpect(jsonPath("$.data.groups[*].position").value(contains(1, 2)));
    }

    @Test
    @DisplayName("Deleting a group moves its channels after the space's ungrouped channels, in their order")
    void deletedGroup_movesItsChannelsAfterTheUngroupedOnes() throws Exception {
        // Arrange: one ungrouped channel at position 0 and a group holding two channels.
        UUID groupId = createGroupAsAdmin("Projects");
        UUID ungrouped = insertChannel("general", null, 0);
        UUID first = insertChannel("alpha", groupId, 0);
        UUID second = insertChannel("beta", groupId, 1);

        // Act: the admin deletes the group.
        mockMvc.perform(in(tenant, delete("/chat/groups/" + groupId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        // Assert: the two channels follow the ungrouped one in their order.
        List<UUID> order = jdbcTemplate.queryForList("SELECT id FROM kazan.chat_channels WHERE space_id = ? "
                + "ORDER BY position", UUID.class, spaceId);
        assertThat(order).containsExactly(ungrouped, first, second);
    }

    @Test
    @DisplayName("Deleting a group leaves no channel in it and deletes the group")
    void deletedGroup_leavesNoChannelInIt() throws Exception {
        // Arrange: a group holding one channel.
        UUID groupId = createGroupAsAdmin("Projects");
        insertChannel("alpha", groupId, 0);

        // Act: the admin deletes the group.
        mockMvc.perform(in(tenant, delete("/chat/groups/" + groupId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        // Assert: no channel of the space is in a group, and the group is soft deleted.
        Integer stillGrouped = jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.chat_channels "
                + "WHERE space_id = ? AND space_group_id IS NOT NULL", Integer.class, spaceId);
        Boolean deleted = jdbcTemplate.queryForObject("SELECT deleted FROM kazan.chat_space_groups WHERE id = ?",
                Boolean.class, groupId);
        assertThat(stillGrouped).isZero();
        assertThat(deleted).isTrue();
    }

    @Test
    @DisplayName("A rename based on an outdated version answers 409 and keeps the newer name")
    void outdatedVersion_isConflictForRename() throws Exception {
        // Arrange: a group that another admin renamed since this client read version 0.
        UUID groupId = createGroupAsAdmin("Projects");
        jdbcTemplate.update("UPDATE kazan.chat_space_groups SET name = ?, version = 1 WHERE id = ?", "Roadmap",
                groupId);

        // Act and Assert: the rename from the old copy is refused with the outdated-version code.
        mockMvc.perform(in(tenant, put("/chat/groups/" + groupId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Archive\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_051"));
        // Assert: the newer name is kept.
        String storedName = jdbcTemplate.queryForObject("SELECT name FROM kazan.chat_space_groups WHERE id = ?",
                String.class, groupId);
        assertThat(storedName).isEqualTo("Roadmap");
    }

    @Test
    @DisplayName("Two renames in a row, each based on the version the previous one answered, both pass")
    void secondRename_withTheReturnedVersion_passes() throws Exception {
        // Arrange: a first rename answers the group with its raised version.
        UUID groupId = createGroupAsAdmin("Projects");
        String returnedVersion = read(mockMvc.perform(in(tenant, put("/chat/groups/" + groupId),
                        jwtOf(tenant.admin().getUser()), "{\"name\":\"Roadmap\",\"version\":0}"))
                .andExpect(status().isOk())
                .andReturn(), "$.data.groups[0].version");

        // Act and Assert: a second rename based on that version passes and raises it again.
        mockMvc.perform(in(tenant, put("/chat/groups/" + groupId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Archive\",\"version\":" + returnedVersion + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[0].name").value("Archive"))
                .andExpect(jsonPath("$.data.groups[0].version").value(Integer.parseInt(returnedVersion) + 1));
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
        // Act and Assert: renaming a group id that names no group answers 404.
        mockMvc.perform(in(tenant, put("/chat/groups/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Mine\",\"version\":0}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_036"));
    }

    @Test
    @DisplayName("Deleting a group the organization does not have answers 404 with the group code")
    void unknownGroup_isNotFoundForADelete() throws Exception {
        // Act and Assert: deleting a group id that names no group answers 404.
        mockMvc.perform(in(tenant, delete("/chat/groups/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_036"));
    }

    @Test
    @DisplayName("A group of another organization is not found for a rename")
    void foreignGroup_isNotFound() throws Exception {
        // Arrange: a group in a space of another organization.
        Tenant other = newTenant();
        UUID otherSpaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, ?, ?, ?)",
                otherSpaceId, "Outside", 0, other.organization().getId());
        UUID foreignGroupId = insertGroup(other.organization().getId(), otherSpaceId, "Outsiders", 1);

        // Act and Assert: the rename answers as for a missing group.
        mockMvc.perform(in(tenant, put("/chat/groups/" + foreignGroupId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Mine\",\"version\":0}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_036"));
    }

    @Test
    @DisplayName("A deleted group is not found for a rename")
    void deletedGroup_isNotFound() throws Exception {
        // Arrange: a group of this organization that was deleted.
        UUID deletedGroupId = createGroupAsAdmin("Former");
        jdbcTemplate.update("UPDATE kazan.chat_space_groups SET deleted = true WHERE id = ?", deletedGroupId);

        // Act and Assert: the rename answers as for a missing group.
        mockMvc.perform(in(tenant, put("/chat/groups/" + deletedGroupId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Mine\",\"version\":0}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_036"));
    }

    @Test
    @DisplayName("A space at the group limit takes no further group")
    void groupLimitReached_refusesTheNext() throws Exception {
        // Arrange: the space holds as many live groups as the limit allows.
        for (int position = 1; position <= ChatConstant.MAX_GROUPS_PER_SPACE; position++) {
            insertGroup(organizationId, spaceId, "Group " + position, position);
        }

        // Act and Assert: one more group is refused with the limit code.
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
    @DisplayName("A channel topic is stored without its surrounding spaces")
    void channelTopic_isStoredTrimmed() throws Exception {
        // Act: the admin creates a channel in the space with spaces around its topic.
        String channelId = createChannelWithTopicAsAdmin("  Release planning ");

        // Assert: the stored topic has no surrounding spaces.
        String topic = jdbcTemplate.queryForObject("SELECT topic FROM kazan.chat_channels WHERE id = ?",
                String.class, UUID.fromString(channelId));
        assertThat(topic).isEqualTo("Release planning");
    }

    @Test
    @DisplayName("An update with a version and without a topic clears the channel's topic")
    void updateWithoutTopic_clearsTheTopic() throws Exception {
        // Arrange: a channel of the space with a topic.
        String channelId = createChannelWithTopicAsAdmin("Release planning");

        // Act: the admin updates the channel with its version and space, and without a topic.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"release\",\"purpose\":\"GENERAL\",\"spaceId\":\"" + spaceId
                                + "\",\"version\":0}"))
                .andExpect(status().isOk());

        // Assert: the stored topic is gone.
        String topic = jdbcTemplate.queryForObject("SELECT topic FROM kazan.chat_channels WHERE id = ?",
                String.class, UUID.fromString(channelId));
        assertThat(topic).isNull();
    }

    @Test
    @DisplayName("A rename without a version, as installed mobile apps send it, keeps the channel's topic")
    void renameWithoutVersion_keepsTheTopic() throws Exception {
        // Arrange: a channel of the space with a topic.
        String channelId = createChannelWithTopicAsAdmin("Release planning");

        // Act: the admin renames the channel without a version and without a topic.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"renamed\",\"purpose\":\"GENERAL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("renamed"));

        // Assert: the stored topic and space are kept.
        String topic = jdbcTemplate.queryForObject("SELECT topic FROM kazan.chat_channels WHERE id = ?",
                String.class, UUID.fromString(channelId));
        UUID storedSpace = jdbcTemplate.queryForObject("SELECT space_id FROM kazan.chat_channels WHERE id = ?",
                UUID.class, UUID.fromString(channelId));
        assertThat(topic).isEqualTo("Release planning");
        assertThat(storedSpace).isEqualTo(spaceId);
    }

    @Test
    @DisplayName("A blank channel topic is refused")
    void blankTopic_isRefused() throws Exception {
        // Arrange: a channel of the space with a topic.
        String channelId = createChannelWithTopicAsAdmin("Release planning");

        // Act and Assert: an update with a blank topic is refused by the request validation.
        mockMvc.perform(in(tenant, put("/chat/channels/" + channelId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"release\",\"purpose\":\"GENERAL\",\"topic\":\"  \",\"version\":0}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }
}
