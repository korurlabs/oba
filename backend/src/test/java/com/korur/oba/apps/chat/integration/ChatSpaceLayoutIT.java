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

// 2. Third-party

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
 * reorders groups and channels, moving a channel into a group; a layout or space order that misses a live
 * item, names one that is gone or names one twice answers 409 KAZ_STA_048 and moves nothing; GET
 * /chat/channels lists a space's ungrouped channels first, then its groups in order, each by channel
 * position. An unknown space answers 404, a body without its lists 422, and a member may neither arrange
 * a space nor order the spaces.
 *
 * Bigger picture:
 * Every member of a space sees the same channel column, so the layout an admin saves must be complete
 * and current, and the channel list must come back in exactly that order.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-24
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

    private void expectStaleLayout(String body) throws Exception {
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_048"));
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

    private static String jsonArray(List<UUID> items) {
        List<String> quoted = new ArrayList<>();
        // Every item is written as a quoted JSON string.
        for (UUID id : items) {
            quoted.add("\"" + id + "\"");
        }
        return "[" + String.join(",", quoted) + "]";
    }

    @Test
    @DisplayName("An admin's layout reorders groups and channels, moves a channel into a group, "
            + "and the channel list follows it")
    void currentLayout_isStoredAndListedInOrder() throws Exception {
        // Arrange: two groups, two ungrouped channels and one channel in each group; the layout swaps the
        // groups and moves general into sales behind leads.
        UUID design = insertGroup("Design", 0);
        UUID sales = insertGroup("Sales", 1);
        UUID general = insertChannel("general", null, 0);
        UUID random = insertChannel("random", null, 1);
        UUID mockups = insertChannel("mockups", design, 0);
        UUID leads = insertChannel("leads", sales, 0);
        String body = "{\"channelIds\":" + jsonArray(List.of(random)) + ",\"groups\":["
                + "{\"spaceGroupId\":\"" + sales + "\",\"channelIds\":" + jsonArray(List.of(leads, general)) + "},"
                + "{\"spaceGroupId\":\"" + design + "\",\"channelIds\":" + jsonArray(List.of(mockups)) + "}]}";

        // Act: the admin saves the layout and gets the space with sales above design.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[*].name").value(contains("Sales", "Design")));

        // Assert: general now sits in sales, and the channel list follows the new layout.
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
        // Arrange: a channel was added after the admin loaded the layout.
        UUID general = insertChannel("general", null, 0);
        UUID added = insertChannel("added", null, 1);

        // Act: the admin saves a layout that names only general, and it answers 409.
        expectStaleLayout("{\"channelIds\":" + jsonArray(List.of(general)) + ",\"groups\":[]}");

        // Assert: the added channel keeps its place.
        Integer addedPosition = jdbcTemplate.queryForObject("SELECT position FROM kazan.chat_channels WHERE id = ?",
                Integer.class, added);
        assertThat(addedPosition).isEqualTo(1);
    }

    @Test
    @DisplayName("A layout that names a channel twice, or names one that is gone, answers 409")
    void repeatedOrRemovedChannel_isRefused() throws Exception {
        // Arrange: the space has one channel.
        UUID general = insertChannel("general", null, 0);

        // Act and Assert: naming it twice, or naming a channel the space does not have, is refused.
        expectStaleLayout("{\"channelIds\":" + jsonArray(List.of(general, general)) + ",\"groups\":[]}");
        expectStaleLayout("{\"channelIds\":" + jsonArray(List.of(general, UUID.randomUUID()))
                + ",\"groups\":[]}");
    }

    @Test
    @DisplayName("A layout that misses a group added meanwhile answers 409 and moves no group")
    void staleGroups_areRefused() throws Exception {
        // Arrange: two groups, the second one added after the admin loaded the layout.
        UUID design = insertGroup("Design", 0);
        UUID sales = insertGroup("Sales", 1);

        // Act: the admin saves a layout that names only design, and it answers 409.
        expectStaleLayout("{\"channelIds\":[],\"groups\":[{\"spaceGroupId\":\"" + design
                + "\",\"channelIds\":[]}]}");

        // Assert: the added group keeps its place.
        Integer salesPosition = jdbcTemplate.queryForObject("SELECT position FROM kazan.chat_space_groups WHERE id = ?",
                Integer.class, sales);
        assertThat(salesPosition).isEqualTo(1);
    }

    @Test
    @DisplayName("A space of another organization answers 404, and a body without its lists answers 422")
    void unknownSpaceOrIncompleteBody_isRefused() throws Exception {
        // Act and Assert: a space ID the organization does not have is not found.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + UUID.randomUUID() + "/layout"),
                        jwtOf(tenant.admin().getUser()), "{\"channelIds\":[],\"groups\":[]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
        // Act and Assert: a layout without its group list is invalid.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        "{\"channelIds\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("An admin's space order is stored, and one missing a live space answers 409")
    void spaceOrder_isStoredAndStaleOrderRefused() throws Exception {
        // Arrange: the organization's live spaces, and the same list the other way round.
        List<UUID> live = jdbcTemplate.queryForList("SELECT id FROM kazan.chat_spaces WHERE organization_id = ? "
                + "AND deleted = false ORDER BY position, id", UUID.class, organizationId);
        List<UUID> reversed = new ArrayList<>(live);
        Collections.reverse(reversed);

        // Act: the admin saves the reversed order.
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.admin().getUser()),
                        "{\"spaceIds\":" + jsonArray(reversed) + "}"))
                .andExpect(status().isOk());

        // Assert: the spaces are stored in the new order, and an order missing a live space answers 409.
        List<UUID> stored = jdbcTemplate.queryForList("SELECT id FROM kazan.chat_spaces WHERE organization_id = ? "
                + "AND deleted = false ORDER BY position", UUID.class, organizationId);
        assertThat(stored).containsExactlyElementsOf(reversed);
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.admin().getUser()),
                        "{\"spaceIds\":" + jsonArray(List.of(spaceId)) + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_048"));
    }

    @Test
    @DisplayName("A member may neither arrange a space nor order the spaces")
    void member_mayNotArrangeOrOrder() throws Exception {
        // Act and Assert: a member saving a layout is refused.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.member().getUser()),
                        "{\"channelIds\":[],\"groups\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        // Act and Assert: a member saving the space order is refused.
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.member().getUser()),
                        "{\"spaceIds\":" + jsonArray(List.of(spaceId)) + "}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }
}
