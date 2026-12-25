package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the member list of a space over HTTP: a space the caller does not read, or that does not exist,
 * answers 404, and an admin lists the readers of a space the admin does not read.
 *
 * Bigger picture:
 * A space must never reach a user who neither reads it nor owns or administers the organization, so its
 * member list answers exactly like a missing space.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("Chat space member list")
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
    @DisplayName("The member list of a space the caller does not read answers 404 with the space code")
    void membersOfAnUnreadSpace_areNotFound() throws Exception {
        // Arrange: the member reads the board space neither by name nor through a group.

        // Act and Assert: its member list answers as a missing space.
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", boardSpaceId.toString()),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }

    @Test
    @DisplayName("An admin lists the readers of a space the admin does not read")
    void membersOfASpace_areListedToAnAdminOutsideIt() throws Exception {
        // Arrange: the admin is named on neither space; the member is named on the team space.

        // Act and Assert: the member list of the team space shows its named reader.
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", teamSpaceId.toString()),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].userId").value(contains(tenant.member().getUser().getId().toString())));
    }

    @Test
    @DisplayName("The member list of an unknown space answers 404 with the space code, even for an admin")
    void membersOfAnUnknownSpace_areNotFound() throws Exception {
        // Arrange: a space ID that names no space of the organization.
        UUID unknownSpaceId = UUID.randomUUID();

        // Act and Assert: the member list answers as a missing space.
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", unknownSpaceId.toString()),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }
}
