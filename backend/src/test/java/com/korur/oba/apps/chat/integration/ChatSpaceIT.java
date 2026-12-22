package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
 *
 * Bigger picture:
 * The space rail of the Chat client is built from this list, so a space must never reach a user who
 * neither reads it nor owns or administers the organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Chat space list")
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
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].organizationGroups[*]").isEmpty());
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
}
