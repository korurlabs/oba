package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the space list over HTTP: a member sees the spaces they read and not the others, an admin sees
 * every space with member false where they do not read it and with the assigned organization group names,
 * a member never sees those names, and the member list of a space the caller does not read answers 404.
 * Proves the named members: an admin gets the users named on a space and not those only a group reaches,
 * and a member gets none.
 * Proves the writes: an admin creates a space that a named member then lists, renames it, and deletes it
 * only once it holds no channel, after which the member no longer lists it; a member may not create one.
 * Proves the member list: a member an admin adds lists the space, a member an admin removes or who leaves
 * no longer lists it, and a member may not remove someone else.
 * Proves the organization groups: a group member lists a space once an admin assigns the group and no
 * longer lists it once the group is taken off, and a group of another organization is not assigned.
 *
 * Bigger picture:
 * The space rail of the Chat client is built from this list, so a space must never reach a user who
 * neither reads it nor owns or administers the organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("Chat space list and writes")
class ChatSpaceIT extends AbstractTenantIT {

    private Tenant tenant;
    private UUID organizationId;
    private UUID boardSpaceId;
    private UUID teamSpaceId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        boardSpaceId = insertSpace("Board", 5);
        teamSpaceId = insertSpace("Team", 6);
        // The member is named on the team space, which also carries a custom group.
        jdbcTemplate.update("INSERT INTO kazan.chat_space_members (space_id, user_id) VALUES (?, ?)",
                teamSpaceId, tenant.member().getUser().getId());
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organization_groups (id, organization_id, name, type) "
                + "VALUES (?, ?, 'Developers', 'CUSTOM'::shrine_organization_group_type_enum)", groupId,
                organizationId);
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (space_id, group_id) VALUES (?, ?)",
                teamSpaceId, groupId);
    }

    private UUID insertSpace(String name, int position) {
        UUID spaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, ?, ?, ?)",
                spaceId, name, position, organizationId);
        return spaceId;
    }

    @Test
    @DisplayName("A member lists the spaces they read, without organization group names")
    void member_listsTheSpacesTheyRead() throws Exception {
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(teamSpaceId.toString())))
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(boardSpaceId.toString()))))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].member").value(contains(true)))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].memberCount").value(contains(1)))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].organizationGroups[*]").isEmpty())
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].memberIds[*]").isEmpty());
    }

    @Test
    @DisplayName("An admin gets the users named on a space, without a reader that only a group reaches")
    void admin_getsOnlyTheNamedMembers() throws Exception {
        // Arrange: the admin reads the team space through a custom group only
        UUID groupId = insertCustomGroup(organizationId, "Directors", tenant.admin().getUser().getId());
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (space_id, group_id) VALUES (?, ?)",
                teamSpaceId, groupId);

        // Act and Assert
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].memberCount").value(contains(2)))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].memberIds[*]")
                        .value(contains(tenant.member().getUser().getId().toString())))
                .andExpect(jsonPath("$.data[?(@.id == '" + boardSpaceId + "')].memberIds[*]").isEmpty());
    }

    @Test
    @DisplayName("An admin lists every space, with member false and the organization group names")
    void admin_listsEverySpaceWithGroupNames() throws Exception {
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(boardSpaceId.toString())))
                .andExpect(jsonPath("$.data[?(@.id == '" + boardSpaceId + "')].member").value(contains(false)))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].organizationGroups[*].name")
                        .value(contains("Developers")));
    }

    @Test
    @DisplayName("The member list of a space the caller does not read answers 404 with the space code")
    void membersOfAnUnreadSpace_areNotFound() throws Exception {
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", boardSpaceId.toString()),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }

    private String createSpaceAsAdmin(String name, UUID memberId) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post("/chat/spaces"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"" + name + "\",\"memberIds\":[\"" + memberId + "\"]}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result, "$.data.id");
    }

    @Test
    @DisplayName("A space an admin creates with a member is listed to that member, after the existing spaces")
    void createdSpace_isListedToItsNamedMember() throws Exception {
        // Act
        String spaceId = createSpaceAsAdmin("  Engineering ", tenant.member().getUser().getId());

        // Assert
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + spaceId + "')].name").value(contains("Engineering")))
                .andExpect(jsonPath("$.data[?(@.id == '" + spaceId + "')].position").value(contains(7)))
                .andExpect(jsonPath("$.data[?(@.id == '" + spaceId + "')].memberCount").value(contains(2)));
    }

    @Test
    @DisplayName("A member may not create a space")
    void member_mayNotCreateASpace() throws Exception {
        mockMvc.perform(in(tenant, post("/chat/spaces"), jwtOf(tenant.member().getUser()),
                        "{\"name\":\"Mine\",\"memberIds\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    @Test
    @DisplayName("An admin renames a space")
    void admin_renamesASpace() throws Exception {
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Directors\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Directors"));
    }

    @Test
    @DisplayName("A space that holds a channel is not deleted; once empty it is, and its member loses it")
    void deleteSpace_isRefusedWhileItHoldsAChannel() throws Exception {
        // Arrange
        String spaceId = createSpaceAsAdmin("Temporary", tenant.member().getUser().getId());
        UUID channelId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id, space_id) VALUES (?, 'Temp', ?, 'TEXT', 'GENERAL', 'PUBLIC', ?, ?::uuid)",
                channelId, "temp-" + uniqueSuffix().substring(0, 8), organizationId, spaceId);

        // Act and Assert: refused while the channel is live
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + spaceId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_045"));

        // Act and Assert: deleted once the channel is gone, and the member no longer lists it
        jdbcTemplate.update("UPDATE kazan.chat_channels SET deleted = true WHERE id = ?", channelId);
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + spaceId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(spaceId))));
    }

    @Test
    @DisplayName("A member an admin adds to a space lists it")
    void addedMember_gainsTheSpace() throws Exception {
        // Act
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/members"), jwtOf(tenant.admin().getUser()),
                        "{\"userIds\":[\"" + tenant.member().getUser().getId() + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(boardSpaceId.toString()));

        // Assert
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(boardSpaceId.toString())));
    }

    @Test
    @DisplayName("A member an admin removes from a space no longer lists it")
    void removedMember_losesTheSpace() throws Exception {
        // Act
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + teamSpaceId + "/members/"
                        + tenant.member().getUser().getId()), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        // Assert
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(teamSpaceId.toString()))));
    }

    @Test
    @DisplayName("A member leaves a space but may not remove someone else from it")
    void member_leavesButMayNotRemoveOthers() throws Exception {
        // Act and Assert: removing the admin is refused
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + teamSpaceId + "/members/"
                        + tenant.admin().getUser().getId()), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_016"));

        // Act and Assert: leaving is allowed, and the space is gone from the member's list
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + teamSpaceId + "/members/"
                        + tenant.member().getUser().getId()), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(teamSpaceId.toString()))));
    }

    private UUID insertCustomGroup(UUID groupOrganizationId, String name, UUID memberId) {
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organization_groups (id, organization_id, name, type) "
                + "VALUES (?, ?, ?, 'CUSTOM'::shrine_organization_group_type_enum)", groupId, groupOrganizationId,
                name);
        jdbcTemplate.update("INSERT INTO shrine.organization_group_members (group_id, user_id) VALUES (?, ?)",
                groupId, memberId);
        return groupId;
    }

    @Test
    @DisplayName("A group member lists a space once the group is assigned and no longer once it is taken off")
    void groupMember_gainsAndLosesTheSpaceWithTheGroup() throws Exception {
        // Arrange
        UUID groupId = insertCustomGroup(organizationId, "Directors", tenant.member().getUser().getId());

        // Act and Assert: assigning the group answers the space and the member lists it
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.admin().getUser()), "{\"groupIds\":[\"" + groupId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(boardSpaceId.toString()))
                .andExpect(jsonPath("$.data.organizationGroups[*].name").value(contains("Directors")));
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(boardSpaceId.toString())));

        // Act and Assert: taking the group off removes the space from the member's list
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + boardSpaceId + "/organization-groups/" + groupId),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(boardSpaceId.toString()))));

        // Act and Assert: a group no longer assigned is not found
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + boardSpaceId + "/organization-groups/" + groupId),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_035"));
    }

    @Test
    @DisplayName("A group of another organization is not assigned")
    void foreignGroup_isNotAssigned() throws Exception {
        // Arrange
        Tenant other = newTenant();
        UUID foreignGroupId = insertCustomGroup(other.organization().getId(), "Outsiders",
                other.member().getUser().getId());

        // Act and Assert
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.admin().getUser()), "{\"groupIds\":[\"" + foreignGroupId + "\"]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("APP_NOT_001"));
        Integer links = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.chat_space_organization_groups WHERE space_id = ?", Integer.class,
                boardSpaceId);
        assertThat(links).isZero();
    }

    @Test
    @DisplayName("A member may not assign an organization group to a space")
    void member_mayNotAssignAGroup() throws Exception {
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.member().getUser()), "{\"groupIds\":[\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }
}
