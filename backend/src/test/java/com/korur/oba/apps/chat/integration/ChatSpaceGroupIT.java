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

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the groups (sections) of a chat space over HTTP: an admin creates groups, which go last in the
 * space, renames one, and deletes one, whose channels then sit at the top of the space after the
 * channels already there, in their order. A member may not create a group, and a group ID the
 * organization does not have answers 404.
 *
 * Bigger picture:
 * The channel column of the Chat client lists a space's ungrouped channels on top and then its groups,
 * so deleting a group must never hide its channels or mix up the order above them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-23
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
        // Act
        createGroupAsAdmin("Projects");
        UUID secondId = createGroupAsAdmin("Archive");

        // Assert
        mockMvc.perform(in(tenant, put("/chat/groups/" + secondId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"  Old projects \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[*].name").value(contains("Projects", "Old projects")))
                .andExpect(jsonPath("$.data.groups[*].position").value(contains(0, 1)));
    }

    @Test
    @DisplayName("Deleting a group moves its channels to the top of the space, after the ungrouped ones, in order")
    void deletedGroup_movesItsChannelsUp() throws Exception {
        // Arrange
        UUID groupId = createGroupAsAdmin("Projects");
        UUID ungrouped = insertChannel("general", null, 0);
        UUID first = insertChannel("alpha", groupId, 0);
        UUID second = insertChannel("beta", groupId, 1);

        // Act
        mockMvc.perform(in(tenant, delete("/chat/groups/" + groupId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        // Assert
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
        mockMvc.perform(in(tenant, post("/chat/spaces/" + spaceId + "/groups"), jwtOf(tenant.member().getUser()),
                        "{\"name\":\"Mine\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    @Test
    @DisplayName("A group the organization does not have answers 404 with the group code")
    void unknownGroup_isNotFound() throws Exception {
        mockMvc.perform(in(tenant, delete("/chat/groups/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_036"));
    }
}
