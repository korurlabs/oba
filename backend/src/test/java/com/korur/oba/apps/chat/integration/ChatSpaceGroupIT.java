package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the groups (sections) of a chat space over HTTP: an admin creates groups, which go last in the
 * space, and renames one. A space takes a limited number of groups and a group needs a name. A member
 * may not create a group, and a group id the organization does not have answers 404.
 *
 * Bigger picture:
 * The channel column of the Chat client lists a space's ungrouped channels on top and then its groups,
 * in the order the groups were created.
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
                        "{\"name\":\"  Old projects \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[*].name").value(contains("Projects", "Old projects")))
                .andExpect(jsonPath("$.data.groups[*].position").value(contains(1, 2)));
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
                        "{\"name\":\"Mine\"}"))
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
                        "{\"name\":\"Mine\"}"))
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
                        "{\"name\":\"Mine\"}"))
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
}
