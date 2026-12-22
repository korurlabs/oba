package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the shared order of chat spaces and the shared channel layout of one space over HTTP: an admin
 * reorders groups and channels, moving a channel into a group; a layout or space order built from an old
 * list answers 409 KAZ_STA_048 and moves nothing; GET /chat/channels lists a space's ungrouped channels
 * first, then its groups in order, each by channel position. A member may not arrange a space.
 *
 * Bigger picture:
 * Every member of a space sees the same channel column, so the layout an admin saves must be complete
 * and current, and the channel list must come back in exactly that order.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-23
 */
@DisplayName("Chat space layout and order")
class ChatSpaceLayoutIT extends AbstractTenantIT {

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

    private UUID insertGroup(String name, int position) {
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_space_groups (id, name, position, space_id, organization_id) "
                + "VALUES (?, ?, ?, ?, ?)", groupId, name, position, spaceId, organizationId);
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

    private static String ids(List<UUID> ids) {
        List<String> quoted = new ArrayList<>();
        for (UUID id : ids) {
            quoted.add("\"" + id + "\"");
        }
        return "[" + String.join(",", quoted) + "]";
    }

    @Test
    @DisplayName("An admin's layout reorders groups and channels, moves a channel into a group, "
            + "and the channel list follows it")
    void currentLayout_isStoredAndListedInOrder() throws Exception {
        // Arrange
        UUID design = insertGroup("Design", 0);
        UUID sales = insertGroup("Sales", 1);
        UUID general = insertChannel("general", null, 0);
        UUID random = insertChannel("random", null, 1);
        UUID mockups = insertChannel("mockups", design, 0);
        UUID leads = insertChannel("leads", sales, 0);
        String body = "{\"channelIds\":" + ids(List.of(random)) + ",\"groups\":["
                + "{\"spaceGroupId\":\"" + sales + "\",\"channelIds\":" + ids(List.of(leads, general)) + "},"
                + "{\"spaceGroupId\":\"" + design + "\",\"channelIds\":" + ids(List.of(mockups)) + "}]}";

        // Act
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[*].name").value(contains("Sales", "Design")));

        // Assert
        UUID generalGroup = jdbcTemplate.queryForObject("SELECT space_group_id FROM kazan.chat_channels WHERE id = ?",
                UUID.class, general);
        assertThat(generalGroup).isEqualTo(sales);
        mockMvc.perform(in(tenant, get("/chat/channels"), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.spaceId == '" + spaceId + "')].id").value(contains(
                        random.toString(), leads.toString(), general.toString(), mockups.toString())));
    }

    @Test
    @DisplayName("A layout that misses a channel added meanwhile answers 409 and moves nothing")
    void staleLayout_isRefused() throws Exception {
        // Arrange
        UUID general = insertChannel("general", null, 0);
        UUID added = insertChannel("added", null, 1);
        String body = "{\"channelIds\":" + ids(List.of(general)) + ",\"groups\":[]}";

        // Act
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_048"));

        // Assert
        Integer addedPosition = jdbcTemplate.queryForObject("SELECT position FROM kazan.chat_channels WHERE id = ?",
                Integer.class, added);
        assertThat(addedPosition).isEqualTo(1);
    }

    @Test
    @DisplayName("An admin's space order is stored, and one missing a live space answers 409")
    void spaceOrder_isStoredAndStaleOrderRefused() throws Exception {
        // Arrange
        List<UUID> live = jdbcTemplate.queryForList("SELECT id FROM kazan.chat_spaces WHERE organization_id = ? "
                + "AND deleted = false ORDER BY position, id", UUID.class, organizationId);
        List<UUID> reversed = new ArrayList<>(live);
        Collections.reverse(reversed);

        // Act
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.admin().getUser()),
                        "{\"spaceIds\":" + ids(reversed) + "}"))
                .andExpect(status().isOk());

        // Assert
        List<UUID> stored = jdbcTemplate.queryForList("SELECT id FROM kazan.chat_spaces WHERE organization_id = ? "
                + "AND deleted = false ORDER BY position", UUID.class, organizationId);
        assertThat(stored).containsExactlyElementsOf(reversed);
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.admin().getUser()),
                        "{\"spaceIds\":" + ids(List.of(spaceId)) + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_048"));
    }

    @Test
    @DisplayName("A member may not arrange a space")
    void member_mayNotArrangeASpace() throws Exception {
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.member().getUser()),
                        "{\"channelIds\":[],\"groups\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }
}
